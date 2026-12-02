#!/usr/bin/env python3
"""DevStatus hook: record "where was I?" for a Claude Code project.

This file is copied into each project by DevStatus' install.py. Edit hook/status.py
in the DevStatus repo, then re-run the installer; do not edit the copy.

Usage:
  status.py write [--force]   Stop / SessionEnd hook: write .claude/NOW.md, queue a push
  status.py show              SessionStart hook: print .claude/NOW.md
  status.py push ...          internal: detached background upload

Hook modes always exit 0 and log problems to .claude/devstatus.log.
Standard library only, Python 3.8+.
"""
from __future__ import annotations

import base64
import contextlib
import functools
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path

API = "https://api.github.com"
PUSH_INTERVAL = 120  # seconds between uploads
NETWORK_TIMEOUT = 5
BUDGET = 2.0  # seconds of foreground work in "write"
END_BUDGET = 6.0  # for "write --force" at session end; the hook is cut off at 10
GIT_LIMIT = 1.5  # longest wait for one git command
STATUS_LIMIT = 4.0  # "status" is the slow one, notably while Windows is busy

MAX_NOW_LINES = 60
MAX_SHOW_CHARS = 9500  # SessionStart output above 10,000 chars is not inlined
MAX_TODOS = 100
MAX_TODO_CHARS = 120
MAX_FILES = 100
MAX_FILES_CHARS = 600
MAX_MESSAGE_CHARS = 300
MAX_LOG_BYTES = 100_000

STATE = ".claude/.devstatus-state"
NOW = ".claude/NOW.md"
LOG = ".claude/devstatus.log"
SHOW_PREFIX = "Previous session state (auto-recorded by DevStatus):"

SECRET_PATTERNS = re.compile(
    r"gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|sk-[A-Za-z0-9_-]{20,}|AKIA[0-9A-Z]{16}"
)
TODO_STATUSES = ("pending", "in_progress", "completed")


class Superseded(Exception):
    """A newer snapshot is waiting; this upload should be abandoned."""


# --------------------------------------------------------------------------- helpers


def log(root, message):
    """Append to the project's log file. Never raises."""
    try:
        if root is None or not Path(root).is_dir():
            return
        path = Path(root) / LOG
        path.parent.mkdir(parents=True, exist_ok=True)
        if path.exists() and path.stat().st_size > MAX_LOG_BYTES:
            path.write_bytes(path.read_bytes()[-MAX_LOG_BYTES // 2:])
        stamp = datetime.now().astimezone().isoformat(timespec="seconds")
        with open(path, "a", encoding="utf-8", errors="replace") as handle:
            handle.write("%s %s\n" % (stamp, redact(str(message))))
    except Exception:
        pass


def redact(text):
    token = os.environ.get("DEVSTATUS_TOKEN")
    if token and len(token) >= 8:  # a short placeholder would mangle ordinary words
        text = text.replace(token, "[redacted]")
    return SECRET_PATTERNS.sub("[redacted]", text)


def clip(text, limit):
    """One line, redacted, at most `limit` characters."""
    # Redact before truncating, so a cut token cannot slip past the patterns.
    text = " ".join(redact(str(text)).split())
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def run(cmd, cwd=None, timeout=5.0, problems=None):
    """Return stdout of a command, or None if it failed; `problems` collects the reason."""
    try:
        done = subprocess.run(
            cmd,
            cwd=None if cwd is None else str(cwd),
            stdin=subprocess.DEVNULL,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=timeout,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
    except subprocess.TimeoutExpired:
        reason = "timed out after %.1fs" % timeout
    except (OSError, subprocess.SubprocessError) as error:
        reason = repr(error)
    else:
        if done.returncode == 0:
            return done.stdout.decode("utf-8", "replace")
        detail = " ".join(done.stderr.decode("utf-8", "replace").split())
        reason = "exit %d %s" % (done.returncode, detail[:200])
    if problems is not None:
        problems.append(reason)
    return None


def atomic_write(root, path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    # The temp name shares the state file's prefix so that .gitignore covers it.
    temp = Path(root) / ("%s.tmp%d" % (STATE, os.getpid()))
    temp.parent.mkdir(parents=True, exist_ok=True)
    with open(temp, "w", encoding="utf-8", errors="replace", newline="\n") as handle:
        handle.write(text)
    for attempt in range(5):
        try:
            os.replace(str(temp), str(path))
            return
        except PermissionError:  # Windows: target briefly open elsewhere
            if attempt == 4:
                temp.unlink()
                raise
            time.sleep(0.05)


def read_state(root):
    try:
        with open(Path(root) / STATE, encoding="utf-8") as handle:
            state = json.load(handle)
        return state if isinstance(state, dict) else {}
    except (OSError, ValueError):
        return {}


@contextlib.contextmanager
def locked_state(root):
    """Read-modify-write the state file while holding a lock file."""
    lock = Path(root) / (STATE + ".lock")
    lock.parent.mkdir(parents=True, exist_ok=True)
    give_up = time.monotonic() + 1.0
    while True:
        try:
            os.close(os.open(str(lock), os.O_CREAT | os.O_EXCL | os.O_WRONLY))
            break
        except (FileExistsError, PermissionError):
            with contextlib.suppress(OSError):
                if time.time() - lock.stat().st_mtime > 10:  # left behind by a crash
                    lock.unlink()
                    continue
            if time.monotonic() > give_up:
                raise TimeoutError("state file is locked")
            time.sleep(0.02)
    try:
        state = read_state(root)
        yield state
        atomic_write(root, Path(root) / STATE, json.dumps(state, ensure_ascii=False))
    finally:
        with contextlib.suppress(OSError):
            lock.unlink()


# --------------------------------------------------------------------------- collection


def environment():
    if os.environ.get("REMOTE_CONTAINERS") or os.path.exists("/.dockerenv"):
        return "devcontainer"
    if os.environ.get("WSL_DISTRO_NAME"):
        return "wsl"
    if os.name == "nt":
        return "windows"
    return "linux"


def on_windows_drive(path, mounts="/proc/mounts"):
    """True inside WSL for a path on a Windows drive such as /mnt/c."""
    try:
        with open(mounts, encoding="utf-8", errors="replace") as handle:
            table = [line.split() for line in handle]
    except OSError:
        return False
    target = os.path.realpath(str(path))
    best, windows = "", False
    for fields in table:
        if len(fields) < 4:
            continue
        # Spaces and backslashes in mount points are written as octal escapes.
        point = re.sub(r"\\([0-7]{3})", lambda m: chr(int(m.group(1), 8)), fields[1])
        inside = target == point or target.startswith(point.rstrip("/") + "/")
        if inside and len(point) >= len(best):  # the deepest, latest mount wins
            best = point
            windows = fields[2] == "drvfs" or "aname=drvfs" in fields[3]
    return windows


@functools.lru_cache(maxsize=None)
def git_executable(root):
    """Windows' git for a Windows-drive project seen from WSL, otherwise plain git.

    From WSL, Linux git takes seconds to run "status" on a Windows drive.
    """
    if on_windows_drive(root):
        found = shutil.which("git.exe")
        # It may be unable to run (interop disabled) or refuse this repository.
        if found and run([found, "rev-parse", "--git-dir"], root, 1.0) is not None:
            return found
    return "git"


def git(root, deadline, *args, problems=None, limit=GIT_LIMIT):
    executable = git_executable(str(root))
    timeout = min(max(deadline - time.monotonic(), 0.3), limit)
    base = [executable, "--no-optional-locks", "-c", "core.quotepath=off"]
    return run(base + list(args), root, timeout, problems)


def in_repository(root):
    """Whether the folder belongs to a git repository, judged without running git."""
    here = Path(root).resolve()
    return any((folder / ".git").exists() for folder in (here, *here.parents))


def head_branch(root):
    """The checked-out branch, read from .git/HEAD without running git.

    None means a detached HEAD; "unknown" means it could not be read.
    """
    try:
        here = Path(root).resolve()
        for folder in (here, *here.parents):
            entry = folder / ".git"
            if not entry.exists():
                continue
            if entry.is_file():  # a worktree or submodule: "gitdir: <path>"
                pointer = entry.read_text(encoding="utf-8").strip()
                entry = folder / pointer[len("gitdir:"):].strip()
            head = (entry / "HEAD").read_text(encoding="utf-8").strip()
            if head.startswith("ref: refs/heads/"):
                return head[len("ref: refs/heads/"):]
            return None if re.fullmatch(r"[0-9a-f]{40,}", head) else "unknown"
    except (OSError, ValueError):
        pass
    return "unknown"


def project_name(root, deadline, previous=None):
    """The origin repository's name, else the folder's.

    `previous` is kept when git gives no answer, so a failed call cannot rename the row.
    """
    url = git(root, deadline, "remote", "get-url", "origin")
    if url is None and previous:
        return previous
    url = (url or "").strip()
    # Only the last path segment is kept, so credentials in the URL never leak.
    name = re.split(r"[/\\:]", url.rstrip("/\\"))[-1] if url else ""
    if name.endswith(".git"):
        name = name[:-4]
    name = name or Path(root).resolve().name
    return re.sub(r"[^A-Za-z0-9._-]+", "-", name).strip(".-") or "project"


def parse_status(raw):
    """Parse `git status --porcelain=v1 --branch -z`."""
    result = {"branch": None, "ahead": 0, "behind": 0, "uncommitted": []}
    fields = iter(raw.split("\0"))
    for field in fields:
        if field.startswith("## "):
            head = field[3:]
            for prefix in ("No commits yet on ", "Initial commit on "):
                if head.startswith(prefix):
                    head = head[len(prefix):]
            if head != "HEAD (no branch)":
                result["branch"] = head.split("...")[0].split(" [")[0]
            for key in ("ahead", "behind"):
                found = re.search(r"\[.*?%s (\d+)" % key, head)
                if found:
                    result[key] = int(found.group(1))
        elif len(field) > 3:
            code, path = field[:2], field[3:]
            if "R" in code or "C" in code:
                next(fields, None)  # the original path of a rename or copy
            if path == NOW or path == LOG or path.startswith(STATE):
                continue
            result["uncommitted"].append({"status": code.strip(), "path": path})
    return result


def collect_git(root, deadline):
    """Branch, upstream distance, changed file names and last commit. Never diff content."""
    problems = []
    # First, so that the slowest and most useful command gets the most time.
    raw = git(
        root, deadline, "status", "--porcelain=v1", "--branch", "-z",
        problems=problems, limit=STATUS_LIMIT,
    )
    if raw is None:
        if not in_repository(root):
            return None
        executable = os.path.basename(git_executable(str(root)))
        log(root, "%s status failed: %s" % (executable, "".join(problems)))
        info = {"branch": head_branch(root), "ahead": 0, "behind": 0, "uncommitted": None}
        total = None
    else:
        info = parse_status(raw)
        total = len(info["uncommitted"])
        info["uncommitted"] = info["uncommitted"][:MAX_FILES]
    commit = None
    line = git(root, deadline, "log", "-1", "--format=%h%x00%s")
    if line and "\0" in line:
        short, subject = line.rstrip("\n").split("\0", 1)
        commit = {"hash": short, "subject": clip(subject, MAX_TODO_CHARS)}
    if not info["branch"]:
        info["branch"] = "detached@%s" % commit["hash"] if commit else "detached"
    info["uncommitted_total"] = total
    info["last_commit"] = commit
    return info


def keep_last_known(root, info, old):
    """Use the previous git state when this one has no file list and shows no change.

    That means the same branch, and the same last commit or one that could not be read.
    """
    if not isinstance(old, dict) or old.get("uncommitted") is None:
        return info
    if info is None or info["uncommitted"] is not None:
        return info
    if info["branch"] != old.get("branch"):
        return info
    if info["last_commit"] not in (None, old.get("last_commit")):
        return info
    log(root, "keeping the last known git state")
    return old


def _todo(content, status):
    return {
        "content": clip(content, MAX_TODO_CHARS),
        "status": status if status in TODO_STATUSES else "pending",
    }


def parse_transcript(path, deadline=None):
    """Extract the latest todo list and assistant text from a transcript JSONL file.

    The format is not a documented interface, so every assumption about it lives here.
    Returns {"todos": list or None, "last_message": str or None, "recognised": bool};
    None means "nothing found", an empty list means "the list is empty".
    """
    todos = None
    last_text, last_id = [], None
    tasks = {}  # task id -> todo, in creation order
    pending = {}  # tool_use id -> (tool name, input), awaiting its result
    recognised = False

    with open(path, encoding="utf-8", errors="replace") as handle:
        for line in handle:
            if deadline is not None and time.monotonic() > deadline:
                raise TimeoutError("transcript too large to parse within the time budget")
            # Cheap pre-filter: most of a large transcript is of no interest.
            if not ('"assistant"' in line or (pending and "tool_result" in line)):
                continue
            try:
                entry = json.loads(line)
                if entry.get("isSidechain"):
                    continue
                kind = entry.get("type")
                message = entry.get("message")
                if kind not in ("assistant", "user") or not isinstance(message, dict):
                    continue
                content = message.get("content")
                if isinstance(content, str):
                    content = [{"type": "text", "text": content}]
                if not isinstance(content, list):
                    continue
                recognised = recognised or kind == "assistant"
                for block in content:
                    if not isinstance(block, dict):
                        continue
                    block_type = block.get("type")
                    if kind == "assistant" and block_type == "text":
                        text = block.get("text")
                        if entry.get("isApiErrorMessage") or not str(text or "").strip():
                            continue
                        # One message may be spread over several lines sharing an id.
                        message_id = message.get("id")
                        if message_id is None or message_id != last_id:
                            last_text, last_id = [], message_id
                        last_text.append(str(text))
                    elif kind == "assistant" and block_type == "tool_use":
                        name, args = block.get("name"), block.get("input")
                        if not isinstance(args, dict):
                            continue
                        if name == "TodoWrite" and isinstance(args.get("todos"), list):
                            todos = [
                                _todo(item["content"], item.get("status"))
                                for item in args["todos"]
                                if isinstance(item, dict) and item.get("content")
                            ]
                        elif name in ("TaskCreate", "TaskUpdate"):
                            pending[block.get("id")] = (name, args)
                    elif kind == "user" and block_type == "tool_result":
                        call = pending.pop(block.get("tool_use_id"), None)
                        if call is None or block.get("is_error"):
                            continue
                        if _apply_task(tasks, call, block, entry.get("toolUseResult")):
                            todos = [dict(task) for task in tasks.values()]
            except Exception:
                continue  # one malformed line must not cost us the rest

    return {
        "todos": None if todos is None else todos[:MAX_TODOS],
        "last_message": "\n".join(last_text) or None,
        "recognised": recognised,
    }


def _apply_task(tasks, call, block, result):
    """Replay one successful TaskCreate / TaskUpdate. True if the list changed."""
    name, args = call
    result = result if isinstance(result, dict) else {}
    if result.get("success") is False:
        return False
    if name == "TaskCreate":
        created = result.get("task")
        task_id = created.get("id") if isinstance(created, dict) else None
        if task_id is None:
            found = re.search(r"Task #(\w+)", json.dumps(block.get("content")))
            task_id = found.group(1) if found else None
        if task_id is None or not args.get("subject"):
            return False
        tasks[str(task_id)] = _todo(args["subject"], "pending")
        return True
    task_id = str(args.get("taskId"))
    if task_id not in tasks:
        return False
    if args.get("status") == "deleted":
        del tasks[task_id]
    else:
        old = tasks[task_id]
        tasks[task_id] = _todo(
            args.get("subject") or old["content"], args.get("status") or old["status"]
        )
    return True


def build_snapshot(root, payload, previous=None, deadline=None, transcript=True):
    deadline = deadline or time.monotonic() + BUDGET
    session = payload.get("session_id")
    before = previous if isinstance(previous, dict) else {}
    info = keep_last_known(root, collect_git(root, deadline), before.get("git"))
    snapshot = {
        "schema": 1,
        "project": project_name(root, deadline, before.get("project")),
        "environment": environment(),
        "updated": datetime.now().astimezone().isoformat(timespec="seconds"),
        "session_id": session,
        "git": info,
        "todos": None,
        "todos_from": None,
        "last_message": None,
    }
    if not transcript:
        return snapshot

    parsed = {}
    path = payload.get("transcript_path")
    if path:
        try:
            # Slow git commands must not leave the parser with no time at all.
            until = max(deadline, time.monotonic() + 0.5)
            parsed = parse_transcript(os.path.expanduser(str(path)), until)
            if not parsed["recognised"]:
                log(root, "transcript: no recognised entries")
        except Exception as error:
            log(root, "transcript skipped: %r" % error)
    todos = parsed.get("todos")
    # The hook input is preferred: the transcript file can lag behind.
    message = payload.get("last_assistant_message") or parsed.get("last_message")
    message = clip(message, MAX_MESSAGE_CHARS) if message else None

    # A fresh session (for example after a container rebuild) has no todo list or reply
    # yet. Keep the unfinished work from before instead of overwriting it with nothing.
    if isinstance(previous, dict):
        old = previous.get("todos")
        if todos is None and old and any(item.get("status") != "completed" for item in old):
            todos = old
            snapshot["todos_from"] = previous.get("todos_from") or (
                previous.get("updated") if previous.get("session_id") != session else None
            )
        message = message or previous.get("last_message")

    snapshot["todos"] = todos
    snapshot["last_message"] = message
    return snapshot


def snapshot_hash(snapshot):
    """Identity of a snapshot, ignoring when and by which session it was taken."""
    content = {k: v for k, v in snapshot.items() if k not in ("updated", "session_id", "todos_from")}
    content["carried"] = bool(snapshot.get("todos_from"))
    encoded = json.dumps(content, sort_keys=True).encode("utf-8")
    return hashlib.sha256(encoded).hexdigest()


# --------------------------------------------------------------------------- rendering


def _escape(text):
    return re.sub(r"([\\`*_\[\]<>#|~])", r"\\\1", text)


def _todo_lines(todos, escape, room):
    shown, hidden_done = list(todos), 0
    if len(shown) > room:
        room -= 2  # space for the two summary lines
        while len(shown) > room and any(t["status"] == "completed" for t in shown):
            del shown[next(i for i, t in enumerate(shown) if t["status"] == "completed")]
            hidden_done += 1
    lines = ["- … %d earlier completed" % hidden_done] if hidden_done else []
    for item in shown[:room]:
        box = "x" if item["status"] == "completed" else " "
        marker = "  ← current" if item["status"] == "in_progress" else ""
        lines.append("- [%s] %s%s" % (box, escape(item["content"]), marker))
    if len(shown) > room:
        lines.append("- … %d more" % (len(shown) - room))
    return lines


def render(snapshot, web=False):
    """NOW.md text. With web=True, escape content so GitHub shows it literally."""
    escape = _escape if web else (lambda text: text)
    info = snapshot.get("git")
    branch = info["branch"] if info else "(no git)"
    meta = "Updated %s · %s" % (snapshot["updated"], snapshot["environment"])
    if info and (info["ahead"] or info["behind"]):
        meta += " · ahead %d, behind %d" % (info["ahead"], info["behind"])

    tail = []
    if info:
        files = info["uncommitted"]
        if files is not None:
            parts, used = [], 0
            for item in files:
                part = clip("%s %s" % (item["status"], item["path"]), MAX_TODO_CHARS)
                if used + len(part) > MAX_FILES_CHARS:
                    break
                used += len(part)
                parts.append("`%s`" % part.replace("`", "'") if web else part)
            rest = info["uncommitted_total"] - len(parts)
            if rest:
                parts.append("… +%d more" % rest)
            tail += ["## Uncommitted", " · ".join(parts) or "clean"]
        commit = info["last_commit"]
        if commit:
            tail += ["## Last commit", "%s %s" % (commit["hash"], escape(commit["subject"]))]
    if snapshot.get("last_message"):
        tail += ["## Claude's last words", '"%s"' % escape(snapshot["last_message"])]

    lines = ["# %s — %s" % (snapshot["project"], escape(branch)), meta]
    todos = snapshot.get("todos")
    if todos:
        heading = "## Todo"
        if snapshot.get("todos_from"):
            heading += " (carried over from %s)" % snapshot["todos_from"]
        lines.append(heading)
        lines += _todo_lines(todos, escape, MAX_NOW_LINES - len(lines) - len(tail))
    return "\n".join(lines + tail) + "\n"


# --------------------------------------------------------------------------- upload


def get_token():
    token = os.environ.get("DEVSTATUS_TOKEN", "").strip()
    if token:
        return token
    return (run(["gh", "auth", "token"], timeout=NETWORK_TIMEOUT) or "").strip() or None


def get_repo():
    repo = os.environ.get("DEVSTATUS_REPO", "").strip()
    return repo if re.fullmatch(r"[A-Za-z0-9-]+/[A-Za-z0-9._-]+", repo) else None


def api(method, url, token, body=None):
    request = urllib.request.Request(
        url,
        data=None if body is None else json.dumps(body).encode("utf-8"),
        method=method,
        headers={
            "Authorization": "Bearer " + token,
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "devstatus-hook",
        },
    )
    with urllib.request.urlopen(request, timeout=NETWORK_TIMEOUT) as response:
        return json.load(response)


def get_file(url, token):
    """(sha, text) of a file in the repo, or (None, None) if it does not exist."""
    try:
        data = api("GET", url, token)
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return None, None
        raise RuntimeError("HTTP %d on GET %s" % (error.code, url)) from None
    return data["sha"], base64.b64decode(data.get("content", "")).decode("utf-8", "replace")


def put_file(url, text, message, token, still_current):
    for attempt in range(3):
        sha, current = get_file(url, token)
        if current == text:
            return
        if not still_current():
            raise Superseded()
        body = {"message": message, "content": base64.b64encode(text.encode("utf-8")).decode("ascii")}
        if sha:
            body["sha"] = sha
        try:
            api("PUT", url, token, body)
            return
        except urllib.error.HTTPError as error:
            # 409 / 422: someone else wrote the file between our GET and PUT.
            if error.code not in (409, 422) or attempt == 2:
                raise RuntimeError("HTTP %d on PUT %s" % (error.code, url)) from None
            time.sleep(0.5 * (attempt + 1))


def push_snapshot(snapshot, repo, token, still_current=lambda: True):
    """Upload projects/<name>.md and .json. False if the remote already matches."""
    base = "%s/repos/%s/contents/projects/%s" % (API, repo, urllib.parse.quote(snapshot["project"]))
    _, remote = get_file(base + ".json", token)
    if remote is not None:
        try:
            if snapshot_hash(json.loads(remote)) == snapshot_hash(snapshot):
                return False
        except (ValueError, AttributeError, TypeError):
            pass  # unreadable remote file: overwrite it
    message = "status: %s (%s)" % (snapshot["project"], snapshot["environment"])
    text = json.dumps(snapshot, indent=2, ensure_ascii=False) + "\n"
    # JSON goes last: once it matches, both files are known to be up to date.
    put_file(base + ".md", render(snapshot, web=True), message, token, still_current)
    put_file(base + ".json", text, message, token, still_current)
    return True


def spawn_pusher(root, digest, force):
    command = [sys.executable, os.path.abspath(__file__), "push", str(root), digest]
    if force:
        command.append("--force")
    options = {
        "stdin": subprocess.DEVNULL,
        "stdout": subprocess.DEVNULL,
        "stderr": subprocess.DEVNULL,
        "cwd": str(root),
    }
    if os.name != "nt":
        subprocess.Popen(command, start_new_session=True, **options)
        return
    flags = subprocess.CREATE_NO_WINDOW | subprocess.CREATE_NEW_PROCESS_GROUP
    breakaway = 0x01000000  # CREATE_BREAKAWAY_FROM_JOB: outlive the hook's process tree
    try:
        subprocess.Popen(command, creationflags=flags | breakaway, **options)
    except OSError:  # the job object does not allow breaking away
        subprocess.Popen(command, creationflags=flags, **options)


def cmd_push(root, digest, force):
    """Background worker. Waits out the debounce interval unless a newer worker takes over."""
    while Path(root).is_dir():  # stop if the project is removed while waiting
        with locked_state(root) as state:
            if state.get("pending_hash") != digest:
                return
            if not force and state.get("pushed_hash") == digest:
                return
            now = time.time()
            since = now - state.get("last_attempt", 0)
            wait = 0 if force or since < 0 else PUSH_INTERVAL - since
            if wait <= 0:
                state["last_attempt"] = now
                snapshot = state["snapshot"]
                break
        time.sleep(min(wait, 5))

    else:
        return

    repo, token = get_repo(), get_token()
    if not repo or not token:
        log(root, "push skipped: %s not available" % ("DEVSTATUS_REPO" if not repo else "token"))
        return
    try:
        pushed = push_snapshot(
            snapshot, repo, token, lambda: read_state(root).get("pending_hash") == digest
        )
    except Superseded:
        return
    with locked_state(root) as state:
        state["pushed_hash"] = digest
    if pushed:
        log(root, "pushed projects/%s to %s" % (snapshot["project"], repo))


# --------------------------------------------------------------------------- hook modes


def read_payload():
    try:
        if sys.stdin is None or sys.stdin.isatty():
            return {}
        data = json.loads(sys.stdin.buffer.read().decode("utf-8", "replace") or "{}")
    except (OSError, ValueError):
        return {}
    return data if isinstance(data, dict) else {}


def resolve_root(payload):
    configured = os.environ.get("CLAUDE_PROJECT_DIR")
    if configured and os.path.isdir(configured):
        return Path(configured)
    here = Path(__file__).resolve()
    if here.parent.name == "hooks" and here.parent.parent.name == ".claude":
        return here.parents[2]
    return Path(payload.get("cwd") or os.getcwd())


def cmd_write(root, payload, force):
    deadline = time.monotonic() + (END_BUDGET if force else BUDGET)
    if not payload:
        log(root, "no hook input on stdin; recording git state only")
    previous = read_state(root).get("snapshot")
    snapshot = build_snapshot(root, payload, previous, deadline)
    atomic_write(root, root / NOW, render(snapshot))
    digest = snapshot_hash(snapshot)
    with locked_state(root) as state:
        state["snapshot"] = snapshot
        state["pending_hash"] = digest
        needed = force or state.get("pushed_hash") != digest
    if not needed:
        return
    if not get_repo():
        log(root, "push skipped: DEVSTATUS_REPO is unset or not owner/name")
        return
    spawn_pusher(root, digest, force)


def cmd_show(root):
    path = root / NOW
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8", errors="replace").strip()
    if text:
        output = "%s\n%s\n" % (SHOW_PREFIX, text[:MAX_SHOW_CHARS])
        # Bytes, because a Windows console encoding cannot represent every character.
        sys.stdout.buffer.write(output.encode("utf-8"))
        sys.stdout.flush()


def main(argv):
    root = None
    try:
        mode = argv[0] if argv else ""
        force = "--force" in argv
        if mode == "push":
            root = Path(argv[1])
            cmd_push(root, argv[2], force)
        else:
            payload = read_payload()
            root = resolve_root(payload)
            if mode == "write":
                cmd_write(root, payload, force)
            elif mode == "show":
                cmd_show(root)
            else:
                log(root, "unknown mode: %r" % mode)
    except BaseException as error:  # a hook must never break Claude
        log(root, "%s failed: %r" % (" ".join(argv[:1]), error))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
