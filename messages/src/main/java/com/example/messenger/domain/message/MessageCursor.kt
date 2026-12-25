package com.example.messenger.domain.message

data class MessageCursor(val timestamp: Long, val id: String) : Comparable<MessageCursor> {
    override fun compareTo(other: MessageCursor): Int =
        compareValuesBy(this, other, MessageCursor::timestamp, MessageCursor::id)
}

val Message.cursor: MessageCursor
    get() = MessageCursor(timestamp, id)