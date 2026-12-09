package com.drdisagree.diskgram.data.mapper

import com.drdisagree.diskgram.data.local.entity.ExclusionEntity
import com.drdisagree.diskgram.domain.model.Exclusion

fun ExclusionEntity.toDomain(): Exclusion = Exclusion(
    id = id,
    type = type,
    value = value,
    enabled = enabled,
    createdAt = createdAt
)
