
package com.airping.app.data

import com.airping.app.protocol.WireMessage

enum class IncomingResult { STORED, DUPLICATE, CONFLICT }

class MessageRepository(private val dao: MessageDao) {
    val conversations = dao.observeConversations()
    fun messages(peerId: String, limit: Int) = dao.observeMessages(peerId, limit)
    fun peer(peerId: String) = dao.observePeer(peerId)
    fun incomingSos() = dao.observeIncomingSos()
    fun recentIncoming() = dao.observeRecentIncoming()
    suspend fun peerName(peerId: String) = dao.findPeer(peerId)?.name

    suspend fun savePeer(id: String, name: String) = dao.savePeer(StoredPeer(id, name))

    suspend fun saveOutgoing(message: WireMessage) {
        check(dao.insert(message.record(outgoing = true)) != -1L)
    }

    suspend fun saveIncoming(message: WireMessage): IncomingResult {
        val record = message.record(outgoing = false)
        if (dao.insert(record) != -1L) return IncomingResult.STORED
        val previous = dao.find(record.peerId, record.id, outgoing = false)
        return if (previous == record) IncomingResult.DUPLICATE else IncomingResult.CONFLICT
    }

    suspend fun delivered(peerId: String, id: String) = dao.markDelivered(peerId, id) > 0
    suspend fun failed(peerId: String? = null, id: String? = null) = dao.failPending(peerId, id) > 0

    private fun WireMessage.record(outgoing: Boolean) = StoredMessage(
        peerId = (if (outgoing) recipientId else senderId).toString(),
        id = messageId.toString(),
        outgoing = outgoing,
        body = payload,
        timestamp = timestamp,
        status = if (outgoing) StoredMessage.SENDING else StoredMessage.RECEIVED
    )
}
