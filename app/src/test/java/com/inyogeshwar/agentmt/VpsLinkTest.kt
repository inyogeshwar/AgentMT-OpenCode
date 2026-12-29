package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.agent.tools.SshLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The VPS dialog's quick-fill parser: pasted ssh commands and host strings become host/user/port fields. */
class VpsLinkTest {
    @Test fun parsesSshCommands() {
        val a = SshLink.parse("ssh root@203.0.113.10")!!
        assertEquals("203.0.113.10", a.host); assertEquals("root", a.user); assertNull(a.port)

        val b = SshLink.parse("ssh -p 2222 deploy@vps.example.com")!!
        assertEquals("vps.example.com", b.host); assertEquals("deploy", b.user); assertEquals(2222, b.port)

        val c = SshLink.parse("ssh deploy@vps.example.com -p2222 -i ~/.ssh/id_ed25519")!!
        assertEquals("vps.example.com", c.host); assertEquals("deploy", c.user); assertEquals(2222, c.port)

        val d = SshLink.parse("ssh -l admin 198.51.100.7")!!
        assertEquals("198.51.100.7", d.host); assertEquals("admin", d.user); assertNull(d.port)
    }

    @Test fun parsesUrlsAndBareTargets() {
        val a = SshLink.parse("ssh://ubuntu@host.example.com:2200")!!
        assertEquals("host.example.com", a.host); assertEquals("ubuntu", a.user); assertEquals(2200, a.port)

        val b = SshLink.parse("vps.example.com:2200")!!
        assertEquals("vps.example.com", b.host); assertNull(b.user); assertEquals(2200, b.port)

        val c = SshLink.parse("[2001:db8::1]:2222")!!
        assertEquals("2001:db8::1", c.host); assertNull(c.user); assertEquals(2222, c.port)

        val d = SshLink.parse("203.0.113.5")!!
        assertEquals("203.0.113.5", d.host); assertNull(d.user); assertNull(d.port)
    }

    @Test fun rejectsEmptyOrInvalidInput() {
        assertNull(SshLink.parse(""))
        assertNull(SshLink.parse("   "))
        assertNull(SshLink.parse("ssh"))
        assertNull(SshLink.parse("ssh -p 22"))
    }
}
