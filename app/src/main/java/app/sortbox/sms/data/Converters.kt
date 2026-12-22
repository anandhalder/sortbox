package app.sortbox.sms.data

import androidx.room3.ColumnTypeConverter
import app.sortbox.core.Category

class Converters {
    @ColumnTypeConverter
    fun fromCategory(category: Category): String = category.name

    @ColumnTypeConverter
    fun toCategory(value: String): Category = runCatching { Category.valueOf(value) }.getOrDefault(Category.PERSONAL)
}
