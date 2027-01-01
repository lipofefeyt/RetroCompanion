package com.example.retrocompanion.ui.common

import java.text.Normalizer

private val combiningMarks = Regex("\\p{Mn}+")

/** This text without accents. Plain ASCII, the usual case, is returned as it is. */
private fun String.withoutAccents(): String =
    if (all { it.code < 128 }) this else Normalizer.normalize(this, Normalizer.Form.NFD).replace(combiningMarks, "")

/** Title search: ignores case and accents, so "pokemon" finds "Pokémon". A blank query matches. */
fun titleMatches(
    title: String,
    query: String,
): Boolean = query.isBlank() || title.withoutAccents().contains(query.withoutAccents(), ignoreCase = true)
