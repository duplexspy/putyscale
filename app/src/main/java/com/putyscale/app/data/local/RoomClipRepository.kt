package com.putyscale.app.data.local

import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.repository.ClipRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomClipRepository(
    private val clipDao: ClipDao
) : ClipRepository {
    override fun observeCompletedClips(): Flow<List<CompletedClip>> {
        return clipDao.observeAll().map { entities ->
            entities.map(ClipEntity::toDomain)
        }
    }

    override suspend fun insertClip(clip: CompletedClip) {
        clipDao.insert(ClipEntity.fromDomain(clip))
    }

    override suspend fun deleteClip(clipId: String) {
        clipDao.deleteById(clipId)
    }

    override suspend fun getClipById(clipId: String): CompletedClip? {
        return clipDao.getById(clipId)?.toDomain()
    }
}
