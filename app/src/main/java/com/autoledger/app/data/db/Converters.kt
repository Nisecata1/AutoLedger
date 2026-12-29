package com.autoledger.app.data.db

import androidx.room.TypeConverter
import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.model.RawEventStatus
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType

class Converters {
    @TypeConverter fun fromAccountType(value: AccountType): String = value.name
    @TypeConverter fun toAccountType(value: String): AccountType = AccountType.valueOf(value)

    @TypeConverter fun fromInstitution(value: Institution): String = value.name
    @TypeConverter fun toInstitution(value: String): Institution = Institution.valueOf(value)

    @TypeConverter fun fromTransactionType(value: TransactionType): String = value.name
    @TypeConverter fun toTransactionType(value: String): TransactionType = TransactionType.valueOf(value)

    @TypeConverter fun fromSourceChannel(value: SourceChannel): String = value.name
    @TypeConverter fun toSourceChannel(value: String): SourceChannel = SourceChannel.valueOf(value)

    @TypeConverter fun fromBillStatus(value: BillStatus): String = value.name
    @TypeConverter fun toBillStatus(value: String): BillStatus = BillStatus.valueOf(value)

    @TypeConverter fun fromCaptureSource(value: CaptureSource): String = value.name
    @TypeConverter fun toCaptureSource(value: String): CaptureSource = CaptureSource.valueOf(value)

    @TypeConverter fun fromRawEventStatus(value: RawEventStatus): String = value.name
    @TypeConverter fun toRawEventStatus(value: String): RawEventStatus = RawEventStatus.valueOf(value)
}
