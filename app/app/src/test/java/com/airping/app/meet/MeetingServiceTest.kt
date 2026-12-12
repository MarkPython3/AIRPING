package com.airping.app.meet

import com.airping.app.mesh.SimulatedNetwork
import com.airping.app.protocol.LocationFix
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** People whose MeetingServices talk over the real router and extension code. */
private class MeetMesh(n: Int) {
    val net = SimulatedNetwork(n)
    val fixes = MutableList<LocationFix?>(n) { null }
    val lines = List(n) { mutableListOf<String>() }
    val services = List(n) { i ->
        MeetingService(
            me = { net.nodes[i].id to "P$i" },
            myFix = { fixes[i] },
            send = { kind, to, body -> runBlocking { net.nodes[i].router.extensions.send(kind, to, body) } },
            log = { _, line -> lines[i] += line },
            nameOf = { id -> "P${net.nodes.indexOfFirst { it.id == id }}" }
        )
    }
    init {
        for (i in 0 until n - 1) net.connect(i, i + 1)
        net.nodes.forEachIndexed { i, node -> node.router.extensions.onApp = { kind, p -> services[i].receive(kind, p) } }
    }
    fun id(i: Int) = net.nodes[i].id
    fun at(i: Int, metersNorth: Double, metersEast: Double) {
        fixes[i] = LocationFix(44.0 + metersNorth / 111_195.0, 26.0 + metersEast / (111_195.0 * Math.cos(Math.toRadians(44.0))), 5f, 1)
    }
}

class MeetingServiceTest {
    /** The point travels with 6 decimals, about 10 cm. */
    private fun near(a: LatLon?, b: LatLon?) = assertEquals(0.0, MeetGeometry.distanceMeters(checkNotNull(a), checkNotNull(b)), 0.2)

    @Test
    fun oneToOneMeetsHalfwaySoBothWalkTheSameDistance() = runBlocking {
        val m = MeetMesh(3)
        m.at(0, 0.0, 0.0); m.at(2, 300.0, 400.0)                  // 500 m apart, via a relay
        assertTrue(m.services[0].start(listOf(m.id(2)), groupId = null))
        m.net.run(8)
        val request = m.services[2].state.value.requests.single()
        assertEquals("P0", request.fromName)
        m.services[2].accept(request.id)
        m.net.run(10)
        val a = checkNotNull(m.services[0].state.value.meeting)
        val b = checkNotNull(m.services[2].state.value.meeting)
        assertEquals(Meeting.Phase.ACTIVE, a.phase)
        assertEquals(Meeting.Phase.ACTIVE, b.phase)
        near(a.point, b.point)
        assertEquals(250.0, checkNotNull(a.walk(m.id(0))), 0.5)
        assertEquals(250.0, checkNotNull(b.walk(m.id(2))), 0.5)
        assertEquals(2, b.starts.size)                             // both dots for the picture
        assertTrue("Meeting point set" in m.lines[0] && "Meeting point set" in m.lines[2])
        // Arriving ends it for that person only.
        m.at(2, 150.0, 200.0); m.services[2].moved(checkNotNull(m.fixes[2]))
        assertEquals(Meeting.Phase.ARRIVED, m.services[2].state.value.meeting?.phase)
        assertEquals(Meeting.Phase.ACTIVE, m.services[0].state.value.meeting?.phase)
    }

    @Test
    fun groupPointWaitsForGoAndLateJoinersGetTheSamePoint() = runBlocking {
        val m = MeetMesh(4)
        m.at(0, 0.0, 0.0); m.at(1, 0.0, 200.0); m.at(2, 200.0, 100.0); m.at(3, 50.0, 50.0)
        val gid = UUID(4, 4)
        m.services[0].start(listOf(m.id(1), m.id(2), m.id(3)), gid)
        m.net.run(8)
        m.services[1].accept(m.services[1].state.value.requests.single().id)
        m.services[2].accept(m.services[2].state.value.requests.single().id)
        m.net.run(8)
        assertEquals(Meeting.Phase.WAITING, m.services[0].state.value.meeting?.phase)
        m.services[0].go()
        m.net.run(8)
        val point = checkNotNull(m.services[0].state.value.meeting?.point)
        // Smallest circle: the three walks out from the point are equal (an acute triangle).
        val walks = (0..2).map { checkNotNull(m.services[0].state.value.meeting?.walk(m.id(it))) }
        assertEquals(walks.max(), walks.min(), 1.0)
        near(point, m.services[1].state.value.meeting?.point)
        // P3 accepts late and gets the same point.
        m.services[3].accept(m.services[3].state.value.requests.single().id)
        m.net.run(10)
        near(point, m.services[3].state.value.meeting?.point)
        assertNotNull(m.services[3].state.value.meeting?.starts?.get(m.id(3)))
        // A participant leaving does not end it for others; the requester cancelling does.
        m.services[1].cancel(); m.net.run(6)
        assertEquals(Meeting.Phase.ACTIVE, m.services[2].state.value.meeting?.phase)
        m.services[0].cancel(); m.net.run(6)
        assertEquals(Meeting.Phase.CANCELLED, m.services[2].state.value.meeting?.phase)
        assertEquals(Meeting.Phase.CANCELLED, m.services[3].state.value.meeting?.phase)
    }

    @Test
    fun missingGpsPicksNoPointAndTellsBoth() = runBlocking {
        val m = MeetMesh(2)
        m.at(0, 0.0, 0.0)                                           // P1 has no fix
        m.services[0].start(listOf(m.id(1)), null); m.net.run(5)
        m.services[1].accept(m.services[1].state.value.requests.single().id); m.net.run(5)
        assertEquals(Meeting.Phase.FAILED, m.services[1].state.value.meeting?.phase)
        assertEquals(Meeting.Phase.FAILED, m.services[0].state.value.meeting?.phase)
        assertNull(m.services[0].state.value.meeting?.point)
    }

    @Test
    fun declineEndsAOneToOneRequest() = runBlocking {
        val m = MeetMesh(2)
        m.at(0, 0.0, 0.0)
        m.services[0].start(listOf(m.id(1)), null); m.net.run(5)
        m.services[1].decline(m.services[1].state.value.requests.single().id); m.net.run(5)
        assertEquals(Meeting.Phase.CANCELLED, m.services[0].state.value.meeting?.phase)
        assertTrue("P1 declined" in m.lines[0])
    }

    @Test
    fun geometryBasics() {
        val a = LatLon(44.0, 26.0)
        val b = LatLon(44.0 + 100 / 111_195.0, 26.0)
        assertEquals(100.0, MeetGeometry.distanceMeters(a, b), 0.2)
        assertEquals(0.0, MeetGeometry.bearingDegrees(a, b), 0.01)
        assertEquals(180.0, MeetGeometry.bearingDegrees(b, a), 0.01)
        assertEquals(-90.0, MeetGeometry.signedDegrees(270.0), 1e-9)
        // An obtuse triangle: the point is the middle of the long side, not the circumcentre.
        val far = LatLon(44.0, 26.0 + 1000 / 80_000.0)
        val near = LatLon(44.0 + 10 / 111_195.0, 26.0 + 500 / 80_000.0)
        val p = checkNotNull(MeetGeometry.meetingPoint(listOf(a, far, near)))
        assertEquals(MeetGeometry.distanceMeters(a, p), MeetGeometry.distanceMeters(far, p), 0.5)
    }
}
