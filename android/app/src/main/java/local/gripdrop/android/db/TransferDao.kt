package local.gripdrop.android.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import local.gripdrop.android.model.TransferEntity

@Dao
interface TransferDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(transfer: TransferEntity)

    @Query("SELECT * FROM transfers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransferEntity?

    @Query("SELECT * FROM transfers ORDER BY ts DESC")
    fun getAllAsFlow(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE dir = :dir ORDER BY ts DESC")
    fun getByDirectionAsFlow(dir: String): Flow<List<TransferEntity>>

    @Query("UPDATE transfers SET status = :status, pct = :pct WHERE id = :id")
    suspend fun updateProgress(id: String, status: String, pct: Double)

    @Query("UPDATE transfers SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Delete
    suspend fun delete(transfer: TransferEntity)
}
