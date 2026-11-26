package local.gripdrop.android.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import local.gripdrop.android.model.TransferEntity

@Database(entities = [TransferEntity::class], version = 1, exportSchema = false)
abstract class GripDropDatabase : RoomDatabase() {

    abstract fun transferDao(): TransferDao

    companion object {
        @Volatile
        private var INSTANCE: GripDropDatabase? = null

        fun getInstance(context: Context): GripDropDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    GripDropDatabase::class.java,
                    "gripdrop.db"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
