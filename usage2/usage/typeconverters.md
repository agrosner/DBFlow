# Type converters

Implement `TypeConverter<Data, Model>` to store a custom Kotlin value in a
SQLite column. The database type comes first.

```kotlin
import com.dbflow5.annotation.Column
import com.dbflow5.annotation.PrimaryKey
import com.dbflow5.annotation.Table
import com.dbflow5.converter.TypeConverter

data class Money(val cents: Long)

class MoneyConverter : TypeConverter<Long, Money> {
    override fun getDBValue(model: Money): Long = model.cents
    override fun getModelValue(data: Long): Money = Money(data)
}

@Table
data class Account(
    @PrimaryKey val id: Int,
    @Column(typeConverter = MoneyConverter::class) val balance: Money,
)
```

This converter applies to `balance`. Both conversion methods take non-null
values. Declare the model property nullable if it can be absent.

See the [converter examples](../../tests/src/commonMain/kotlin/com/dbflow5/test/TypeConvertedModels.kt)
for enum and custom primary key conversions.
