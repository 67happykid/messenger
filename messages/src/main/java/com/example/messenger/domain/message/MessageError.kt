package com.example.messenger.domain.message

enum class MessageError {
    Unauthorized, NotFound, Conflict, RateLimited, Timeout, Connection, InvalidData, Unavailable
}