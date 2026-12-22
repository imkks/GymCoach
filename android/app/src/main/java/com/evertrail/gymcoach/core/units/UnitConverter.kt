package com.evertrail.gymcoach.core.units

import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

enum class WeightUnit(val label: String) {
    KG("kg"),
    LB("lb");

    companion object {
        fun fromName(raw: String?): WeightUnit =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) } ?: KG
    }
}

enum class LengthUnit(val label: String) {
    CM("cm"),
    IN("in");

    companion object {
        fun fromName(raw: String?): LengthUnit =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) } ?: CM
    }
}

enum class AppThemeMode(val label: String) {
    DARK("Dark"),
    AMOLED("AMOLED"),
    LIGHT("Light");

    companion object {
        fun fromName(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK
    }
}

/**
 * Pure Kotlin unit conversion & formatting utilities.
 * Room stores canonical SI units (kg, cm); UI converts strictly at display/input boundaries.
 */
object UnitConverter {
    const val KG_TO_LB = 2.20462262
    const val CM_TO_IN = 0.393700787

    fun kgToDisplay(kg: Double, unit: WeightUnit): Double =
        if (unit == WeightUnit.LB) kg * KG_TO_LB else kg

    fun displayToKg(value: Double, unit: WeightUnit): Double =
        if (unit == WeightUnit.LB) value / KG_TO_LB else value

    fun cmToDisplay(cm: Double, unit: LengthUnit): Double =
        if (unit == LengthUnit.IN) cm * CM_TO_IN else cm

    fun displayToCm(value: Double, unit: LengthUnit): Double =
        if (unit == LengthUnit.IN) value / CM_TO_IN else value

    fun defaultStep(unit: WeightUnit): Double =
        if (unit == WeightUnit.LB) 5.0 else 2.5

    fun formatWeight(kg: Double, unit: WeightUnit, includeUnit: Boolean = true): String {
        val v = round(kgToDisplay(kg, unit) * 10.0) / 10.0
        val num = if (abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString()
        else String.format(Locale.US, "%.1f", v)
        return if (includeUnit) "$num ${unit.label}" else num
    }

    fun formatLength(cm: Double, unit: LengthUnit, includeUnit: Boolean = true): String {
        val v = round(cmToDisplay(cm, unit) * 10.0) / 10.0
        val num = if (abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString()
        else String.format(Locale.US, "%.1f", v)
        return if (includeUnit) "$num ${unit.label}" else num
    }
}
