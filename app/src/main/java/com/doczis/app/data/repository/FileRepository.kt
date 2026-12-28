package com.doczis.app.data.repository

import com.doczis.app.data.db.FileDao
import com.doczis.app.data.db.FileEntity
import kotlinx.coroutines.flow.Flow

class FileRepository(private val fileDao: FileDao) {
    val allFiles: Flow<List<FileEntity>> = fileDao.getAllFiles()

    suspend fun insert(file: FileEntity) = fileDao.insert(file)

    suspend fun findByFilePath(filePath: String) = fileDao.findByFilePath(filePath)

    suspend fun findByFileName(fileName: String) = fileDao.findByFileName(fileName)

    suspend fun touch(id: Long, timestamp: Long = System.currentTimeMillis()) = fileDao.touch(id, timestamp)

    suspend fun delete(file: FileEntity) = fileDao.delete(file)

    suspend fun update(id: Long, newName: String, newPath: String) = fileDao.update(id, newName, newPath)

    /**
     * Records a file that was opened/viewed so it shows up on the Documents page.
     * Re-using an existing row when the same path or name is already stored
     * (bumping it to the top of the recent list) instead of duplicating it.
     */
    suspend fun recordViewedFile(fileName: String, filePath: String, fileSize: Long) {
        val byPath = fileDao.findByFilePath(filePath)
        if (byPath != null) {
            fileDao.touch(byPath.id)
            return
        }
        val byName = fileDao.findByFileName(fileName)
        if (byName != null) {
            // The same document may have been re-opened from a different (now
            // readable) location, so refresh the stored path as well.
            fileDao.update(byName.id, fileName, filePath)
            fileDao.touch(byName.id)
            return
        }
        fileDao.insert(FileEntity(fileName = fileName, filePath = filePath, fileSize = fileSize, toolType = "viewed"))
    }

    suspend fun deleteAll() = fileDao.deleteAll()
}
