package com.example

import com.example.data.PhoneUtils
import com.example.model.Chat
import com.example.model.ChatType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DiydorLogicTest {

    @Test
    fun normalize_uzbekLocal9Digits_adds998Prefix() {
        val result = PhoneUtils.normalize("90 123 45 67")
        assertNotNull(result)
        assertEquals("998901234567", result!!.key)
        assertEquals("+998901234567", result.formatted)
        assertEquals("+998 90 123 45 67", result.display)
    }

    @Test
    fun normalize_uzbekFullFormatted_keepsSinglePrefix() {
        val result = PhoneUtils.normalize("+998 (91) 765-43-21")
        assertNotNull(result)
        assertEquals("998917654321", result!!.key)
        assertEquals("+998917654321", result.formatted)
        assertEquals("+998 91 765 43 21", result.display)
    }

    @Test
    fun normalize_invalidShortNumber_returnsNull() {
        assertNull(PhoneUtils.normalize("12345"))
        assertNull(PhoneUtils.normalize(""))
    }

    @Test
    fun localInputValue_stripsUzbekCountryCode() {
        assertEquals("901234567", PhoneUtils.localInputValue("+998901234567"))
        assertEquals("79001234567", PhoneUtils.localInputValue("+79001234567"))
    }

    @Test
    fun initials_handlesSingleAndMultiWordNames() {
        assertEquals("AK", PhoneUtils.initials("Azizbek Karimov"))
        assertEquals("MA", PhoneUtils.initials("Malika"))
        assertEquals("D", PhoneUtils.initials("   "))
    }

    @Test
    fun chatHelpers_resolveDirectPeerAndSelfChatCorrectly() {
        val direct = Chat(
            id = "alice_bob",
            memberUids = listOf("alice", "bob"),
            memberNames = mapOf("alice" to "Aziza", "bob" to "Bobur"),
            memberPhones = mapOf("alice" to "+998901112233", "bob" to "+998904445566"),
            memberColors = mapOf("alice" to "#0B6E75", "bob" to "#D96B43"),
            chatType = "DIRECT"
        )
        assertEquals(ChatType.DIRECT, direct.resolvedChatType())
        assertEquals("bob", direct.peerUid("alice"))
        assertEquals("Bobur", direct.displayTitle("alice", "Saqlangan xabarlar"))
        assertEquals("+998904445566", direct.peerPhone("alice"))
        assertEquals("#D96B43", direct.avatarHex("alice"))

        val selfChat = Chat(
            id = "self_alice",
            memberUids = listOf("alice"),
            memberNames = mapOf("alice" to "Aziza"),
            chatType = "SELF"
        )
        assertEquals(ChatType.SELF, selfChat.resolvedChatType())
        assertEquals("Saqlangan xabarlar", selfChat.displayTitle("alice", "Saqlangan xabarlar"))
    }
}
