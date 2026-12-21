package com.example.messenger.domain.message

interface MessageSession {
    fun reauthorize()
    fun setVisible(chatId: Int, visible: Boolean)
}