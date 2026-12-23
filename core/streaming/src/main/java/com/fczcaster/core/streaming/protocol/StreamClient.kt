package com.fczcaster.core.streaming.protocol

import com.fczcaster.core.model.StreamConfig

interface StreamClient {
    fun connect(config: StreamConfig): Result<Unit>
    fun write(data: ByteArray)
    fun flush()
    fun isConnected(): Boolean
    fun bytesSent(): Long

    /** Port the audio really goes to; 0 while not connected. SHOUTcast may use the typed port + 1. */
    fun port(): Int = 0
    fun disconnect()

    /**
     * Close the socket immediately from ANY thread, without flushing. Closing the socket is the
     * only way to unblock a Socket write stuck on a dead cellular link: Java sockets have no write
     * timeout. Used by StreamingEngine's stall watchdog and the network-lost callback.
     * Default calls disconnect(); override if your disconnect() flushes, because a flush can block.
     */
    fun abort() = disconnect()
}
