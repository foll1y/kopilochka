package com.kopilochka.app.data.local

import androidx.room.withTransaction

interface TransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

class RoomTransactionRunner(
    private val database: KopilochkaDatabase
) : TransactionRunner {
    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction(block)
}

interface SeedEnsure {
    suspend fun ensureSeeded(force: Boolean = false)
}
