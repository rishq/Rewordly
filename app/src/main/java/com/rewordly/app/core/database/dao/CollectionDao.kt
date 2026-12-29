package com.rewordly.app.core.database.dao

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.rewordly.app.core.database.entity.WordEntity
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "collections")
data class WordCollection(@PrimaryKey val id: String, val name: String)

@Entity(
    tableName = "collection_words",
    primaryKeys = ["collectionId", "wordId"],
    indices = [Index("wordId")],
    foreignKeys = [
        ForeignKey(WordCollection::class, ["id"], ["collectionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(WordEntity::class, ["id"], ["wordId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class Membership(val collectionId: String, val wordId: String)

data class CollectionRow(val id: String, val name: String, val size: Int, val selected: Boolean)

@Dao
interface CollectionDao {
    @Query(
        """
        SELECT id, name, COUNT(wordId) AS size, COUNT(CASE WHEN wordId = :word THEN 1 END) > 0 AS selected
        FROM collections LEFT JOIN collection_words ON id = collectionId
        GROUP BY id ORDER BY name COLLATE NOCASE
        """,
    )
    fun observe(word: String): Flow<List<CollectionRow>>

    @Query("SELECT wordId FROM collection_words WHERE collectionId = :id ORDER BY RANDOM() LIMIT :size")
    suspend fun batch(id: String, size: Int): List<String>

    @Query(
        "SELECT id, text FROM words JOIN collection_words ON id=wordId WHERE collectionId=:id ORDER BY text",
    )
    fun words(id: String): Flow<List<WordKeyRow>>

    @Upsert
    suspend fun save(collection: WordCollection)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(link: Membership)

    @Query("DELETE FROM collection_words WHERE collectionId = :collection AND wordId = :word")
    suspend fun remove(collection: String, word: String)
}
