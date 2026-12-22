package com.ounben.amaradio.database.user

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM station_favourite ORDER BY displayOrder ASC, addedAt ASC")
    fun getAllFavoritesFlow(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM station_favourite ORDER BY displayOrder ASC, addedAt ASC")
    suspend fun getAllFavorites(): List<FavoriteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: FavoriteEntity)

    @Update
    suspend fun update(favorite: FavoriteEntity)

    @Delete
    suspend fun delete(favorite: FavoriteEntity)

    @Query("DELETE FROM station_favourite WHERE StationUuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("SELECT EXISTS(SELECT 1 FROM station_favourite WHERE StationUuid = :uuid)")
    suspend fun isFavorite(uuid: String): Boolean

    @Query("SELECT * FROM station_favourite WHERE StationUuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): FavoriteEntity?

    @Query("SELECT MAX(displayOrder) FROM station_favourite")
    suspend fun getMaxOrder(): Int?

    @Transaction
    suspend fun updateAll(stations: List<FavoriteEntity>) {
        deleteAll()
        insertAll(stations)
    }

    @Query("DELETE FROM station_favourite")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(stations: List<FavoriteEntity>)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM station_history ORDER BY lastPlayedAt DESC LIMIT 50")
    fun getAllHistoryFlow(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM station_history ORDER BY lastPlayedAt DESC LIMIT 50")
    suspend fun getAllHistory(): List<HistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(history: HistoryEntity)

    @Query("DELETE FROM station_history WHERE StationUuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("DELETE FROM station_history")
    suspend fun clearAll()

    @Query("SELECT * FROM station_history WHERE StationUuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): HistoryEntity?

    @Transaction
    suspend fun addStation(history: HistoryEntity) {
        insert(history)
        // Keep only top 25 (Match AMARadio legacy limit)
        trimHistory(25)
    }

    @Query("DELETE FROM station_history WHERE StationUuid NOT IN (SELECT StationUuid FROM station_history ORDER BY lastPlayedAt DESC LIMIT :limit)")
    suspend fun trimHistory(limit: Int)
}

@Dao
interface FilterTabDao {
    @Query("SELECT * FROM filter_tab ORDER BY position ASC")
    fun getAllTabsFlow(): Flow<List<FilterTabEntity>>

    @Query("SELECT * FROM filter_tab ORDER BY position ASC")
    suspend fun getAllTabs(): List<FilterTabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tab: FilterTabEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tabs: List<FilterTabEntity>)

    @Query("DELETE FROM filter_tab WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM filter_tab")
    suspend fun deleteAll()

    @Transaction
    suspend fun updateAllTabs(tabs: List<FilterTabEntity>) {
        deleteAll()
        insertAll(tabs)
    }
}

@Dao
interface CustomStationDao {
    @Query("SELECT * FROM custom_station ORDER BY displayOrder ASC, addedAt ASC")
    fun getAllCustomStationsFlow(): Flow<List<CustomStationEntity>>

    @Query("SELECT * FROM custom_station ORDER BY displayOrder ASC, addedAt ASC")
    suspend fun getAllCustomStations(): List<CustomStationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(station: CustomStationEntity)

    @Update
    suspend fun update(station: CustomStationEntity)

    @Delete
    suspend fun delete(station: CustomStationEntity)

    @Query("DELETE FROM custom_station WHERE StationUuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("SELECT * FROM custom_station WHERE StationUuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): CustomStationEntity?

    @Query("SELECT * FROM custom_station WHERE Url = :url LIMIT 1")
    suspend fun getByUrl(url: String): CustomStationEntity?

    @Query("SELECT MAX(displayOrder) FROM custom_station")
    suspend fun getMaxOrder(): Int?

    @Transaction
    suspend fun updateAll(stations: List<CustomStationEntity>) {
        deleteAll()
        insertAll(stations)
    }

    @Query("DELETE FROM custom_station")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(stations: List<CustomStationEntity>)
}

@Dao
interface FavoriteListDao {
    @Query("SELECT * FROM favorite_list ORDER BY displayOrder ASC, createdAt ASC")
    fun getAllListsFlow(): Flow<List<FavoriteListEntity>>

    @Query("SELECT * FROM favorite_list ORDER BY displayOrder ASC, createdAt ASC")
    suspend fun getAllLists(): List<FavoriteListEntity>

    @Query("SELECT MAX(displayOrder) FROM favorite_list")
    suspend fun getMaxListOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertList(list: FavoriteListEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertListsIgnore(lists: List<FavoriteListEntity>)

    @Update
    suspend fun updateLists(lists: List<FavoriteListEntity>)

    @Query("UPDATE favorite_list SET name = :name WHERE id = :listId")
    suspend fun renameList(listId: String, name: String)

    @Query("DELETE FROM favorite_list WHERE id = :listId")
    suspend fun deleteListById(listId: String)

    @Query("SELECT * FROM favorite_list_item ORDER BY listId ASC, displayOrder ASC, addedAt ASC")
    fun getAllItemsFlow(): Flow<List<FavoriteListItemEntity>>

    @Query("SELECT * FROM favorite_list_item ORDER BY listId ASC, displayOrder ASC, addedAt ASC")
    suspend fun getAllItems(): List<FavoriteListItemEntity>

    @Query("SELECT * FROM favorite_list_item WHERE listId = :listId ORDER BY displayOrder ASC, addedAt ASC")
    suspend fun getItemsForList(listId: String): List<FavoriteListItemEntity>

    @Query("SELECT listId FROM favorite_list_item WHERE stationUuid = :stationUuid")
    suspend fun getListIdsForStation(stationUuid: String): List<String>

    @Query("SELECT MAX(displayOrder) FROM favorite_list_item WHERE listId = :listId")
    suspend fun getMaxItemOrder(listId: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: FavoriteListItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<FavoriteListItemEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemsIgnore(items: List<FavoriteListItemEntity>)

    @Query("DELETE FROM favorite_list_item WHERE listId = :listId AND stationUuid = :stationUuid")
    suspend fun removeStationFromList(listId: String, stationUuid: String)

    @Query("DELETE FROM favorite_list_item WHERE stationUuid = :stationUuid")
    suspend fun removeStationFromAllLists(stationUuid: String)

    @Query("DELETE FROM favorite_list_item WHERE listId = :listId")
    suspend fun deleteItemsForList(listId: String)

    @Query("DELETE FROM favorite_list_item")
    suspend fun deleteAllItems()

    @Transaction
    suspend fun replaceListItems(listId: String, items: List<FavoriteListItemEntity>) {
        deleteItemsForList(listId)
        if (items.isNotEmpty()) {
            insertItems(items)
        }
    }
}

@Dao
interface StationAudioDao {
    @Query("SELECT * FROM station_audio_settings")
    fun getAllFlow(): Flow<List<StationAudioEntity>>

    @Query("SELECT * FROM station_audio_settings")
    suspend fun getAll(): List<StationAudioEntity>

    @Query("SELECT * FROM station_audio_settings WHERE stationUuid = :stationUuid LIMIT 1")
    suspend fun getByStationUuid(stationUuid: String): StationAudioEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StationAudioEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<StationAudioEntity>)

    @Query("DELETE FROM station_audio_settings WHERE stationUuid = :stationUuid")
    suspend fun deleteByStationUuid(stationUuid: String)
}
