package com.kopilochka.app.data.local

import androidx.room.TypeConverter
import java.math.BigDecimal

class Converters {
    @TypeConverter
    fun fromBigDecimal(value: BigDecimal?): String? {
        return value?.let {
            if (it.compareTo(BigDecimal.ZERO) == 0) "0"
            else it.stripTrailingZeros().toPlainString()
        }
    }

    @TypeConverter
    fun toBigDecimal(value: String?): BigDecimal? {
        return value?.let { BigDecimal(it) }
    }
}
