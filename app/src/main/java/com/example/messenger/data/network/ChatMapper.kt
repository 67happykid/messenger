package com.example.messenger.data.network

import com.example.messenger.data.network.dto.ChatDto
import com.example.messenger.data.network.dto.ChatPageDto
import com.example.messenger.data.network.dto.UserDto
import com.example.messenger.domain.ChatPage
import com.example.messenger.domain.ChatSummary
import com.example.messenger.domain.UserSummary

class InvalidPayloadException : Exception()

fun UserDto.toDomain(): UserSummary {
    if (id <= 0 || displayName.isBlank()) {
        throw InvalidPayloadException()
    }

    return UserSummary(
        id = id,
        displayName = displayName
    )
}

fun ChatDto.toDomain(): ChatSummary {
    if (id <= 0 || title.isBlank()) {
        throw InvalidPayloadException()
    }

    return ChatSummary(
        id = id,
        title = title,
        lastMessage = lastMessage,
        peer = peer?.toDomain()
    )
}

fun ChatPageDto.toDomain(): ChatPage {
    if (nextCursor != null && nextCursor.isBlank()) {
        throw InvalidPayloadException()
    }

    if (items.map { it.id }.distinct().size != items.size) {
        throw InvalidPayloadException()
    }

    return ChatPage(
        items = items.map { it.toDomain() },
        nextCursor = nextCursor
    )
}