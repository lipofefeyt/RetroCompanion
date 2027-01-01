package com.example.retrocompanion.ui.library

enum class SystemMaker(
    val label: String,
) {
    NINTENDO("Nintendo"),
    SEGA("Sega"),
    SONY("Sony"),
    NEC("NEC"),
    SNK("SNK"),
    ATARI("Atari"),
    OTHER("Other"),
}

/**
 * The systems the Unplayed view offers, in display order, with their RetroAchievements IDs.
 *
 * IDs are from `config/systems.php` in RetroAchievements/RAWeb, as of 2027-01-01. Only systems it
 * marks active belong here: one without games is reported as failing to load.
 */
enum class GameSystem(
    val id: Int,
    val label: String,
    val maker: SystemMaker,
) {
    NES(7, "NES", SystemMaker.NINTENDO),
    SNES(3, "SNES", SystemMaker.NINTENDO),
    NINTENDO_64(2, "Nintendo 64", SystemMaker.NINTENDO),
    GAMECUBE(16, "GameCube", SystemMaker.NINTENDO),
    GAME_BOY(4, "Game Boy", SystemMaker.NINTENDO),
    GAME_BOY_COLOR(6, "Game Boy Color", SystemMaker.NINTENDO),
    GAME_BOY_ADVANCE(5, "Game Boy Advance", SystemMaker.NINTENDO),
    NINTENDO_DS(18, "Nintendo DS", SystemMaker.NINTENDO),
    VIRTUAL_BOY(28, "Virtual Boy", SystemMaker.NINTENDO),
    POKEMON_MINI(24, "Pokémon Mini", SystemMaker.NINTENDO),

    SG_1000(33, "SG-1000", SystemMaker.SEGA),
    MASTER_SYSTEM(11, "Master System", SystemMaker.SEGA),
    MEGA_DRIVE(1, "Mega Drive / Genesis", SystemMaker.SEGA),
    SEGA_CD(9, "Sega CD", SystemMaker.SEGA),
    SEGA_32X(10, "32X", SystemMaker.SEGA),
    SATURN(39, "Saturn", SystemMaker.SEGA),
    DREAMCAST(40, "Dreamcast", SystemMaker.SEGA),
    GAME_GEAR(15, "Game Gear", SystemMaker.SEGA),

    PLAYSTATION(12, "PlayStation", SystemMaker.SONY),
    PLAYSTATION_2(21, "PlayStation 2", SystemMaker.SONY),
    PSP(41, "PlayStation Portable", SystemMaker.SONY),

    PC_ENGINE(8, "PC Engine / TurboGrafx-16", SystemMaker.NEC),
    PC_ENGINE_CD(76, "PC Engine CD / TurboGrafx-CD", SystemMaker.NEC),
    PC_FX(49, "PC-FX", SystemMaker.NEC),

    NEO_GEO_POCKET(14, "Neo Geo Pocket", SystemMaker.SNK),
    NEO_GEO_CD(56, "Neo Geo CD", SystemMaker.SNK),

    ATARI_2600(25, "Atari 2600", SystemMaker.ATARI),
    ATARI_7800(51, "Atari 7800", SystemMaker.ATARI),
    ATARI_LYNX(13, "Atari Lynx", SystemMaker.ATARI),
    ATARI_JAGUAR(17, "Atari Jaguar", SystemMaker.ATARI),

    ARCADE(27, "Arcade", SystemMaker.OTHER),
    THREE_DO(43, "3DO", SystemMaker.OTHER),
    AMSTRAD_CPC(37, "Amstrad CPC", SystemMaker.OTHER),
    APPLE_II(38, "Apple II", SystemMaker.OTHER),
    COLECOVISION(44, "ColecoVision", SystemMaker.OTHER),
    INTELLIVISION(45, "Intellivision", SystemMaker.OTHER),
    MSX(29, "MSX", SystemMaker.OTHER),
    VECTREX(46, "Vectrex", SystemMaker.OTHER),
    WONDERSWAN(53, "WonderSwan", SystemMaker.OTHER),
}

private const val MAX_NAMED_SYSTEMS = 3

/** The systems' names, or only how many there are once naming them all would be too long. */
fun Collection<GameSystem>.summary(): String =
    if (size > MAX_NAMED_SYSTEMS) "$size systems" else joinToString { it.label }
