package com.example.messenger.data.repository

data class MessageCursor(val timestamp: Long, val id: String) : Comparable<MessageCursor> {
    override fun compareTo(other: MessageCursor): Int =
        compareValuesBy(this, other, MessageCursor::timestamp, MessageCursor::id)
}

val ChatMessage.cursor: MessageCursor
    get() = MessageCursor(timestamp, id)
