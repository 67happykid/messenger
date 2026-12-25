package com.example.messenger.data.repository

typealias MessageCursor = com.example.messenger.domain.message.MessageCursor

val ChatMessage.cursor: MessageCursor
    get() = MessageCursor(timestamp, id)
