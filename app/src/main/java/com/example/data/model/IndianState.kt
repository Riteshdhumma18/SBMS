package com.example.data.model

data class IndianState(
    val code: String,
    val name: String,
    val isUnionTerritoryWithoutLegislature: Boolean = false
)

object IndianStates {
    val all: List<IndianState> = listOf(
        IndianState("01", "Jammu & Kashmir"),
        IndianState("02", "Himachal Pradesh"),
        IndianState("03", "Punjab"),
        IndianState("04", "Chandigarh", isUnionTerritoryWithoutLegislature = true),
        IndianState("05", "Uttarakhand"),
        IndianState("06", "Haryana"),
        IndianState("07", "Delhi"),
        IndianState("08", "Rajasthan"),
        IndianState("09", "Uttar Pradesh"),
        IndianState("10", "Bihar"),
        IndianState("11", "Sikkim"),
        IndianState("12", "Arunachal Pradesh"),
        IndianState("13", "Nagaland"),
        IndianState("14", "Manipur"),
        IndianState("15", "Mizoram"),
        IndianState("16", "Tripura"),
        IndianState("17", "Meghalaya"),
        IndianState("18", "Assam"),
        IndianState("19", "West Bengal"),
        IndianState("20", "Jharkhand"),
        IndianState("21", "Odisha"),
        IndianState("22", "Chhattisgarh"),
        IndianState("23", "Madhya Pradesh"),
        IndianState("24", "Gujarat"),
        IndianState("26", "Dadra & Nagar Haveli and Daman & Diu", isUnionTerritoryWithoutLegislature = true),
        IndianState("27", "Maharashtra"),
        IndianState("29", "Karnataka"),
        IndianState("30", "Goa"),
        IndianState("31", "Lakshadweep", isUnionTerritoryWithoutLegislature = true),
        IndianState("32", "Kerala"),
        IndianState("33", "Tamil Nadu"),
        IndianState("34", "Puducherry"),
        IndianState("35", "Andaman & Nicobar Islands", isUnionTerritoryWithoutLegislature = true),
        IndianState("36", "Telangana"),
        IndianState("37", "Andhra Pradesh"),
        IndianState("38", "Ladakh", isUnionTerritoryWithoutLegislature = true)
    )

    fun findByCode(code: String): IndianState? = all.firstOrNull { it.code == code.trim() }

    fun usesUtgst(code: String): Boolean =
        findByCode(code)?.isUnionTerritoryWithoutLegislature == true
}
