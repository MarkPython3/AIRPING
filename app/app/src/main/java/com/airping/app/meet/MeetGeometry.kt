package com.airping.app.meet

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

data class LatLon(val latitude: Double, val longitude: Double)

/** Venue-scale geometry on a flat local projection (errors well under 1% across a festival). */
object MeetGeometry {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun distanceMeters(a: LatLon, b: LatLon): Double {
        val (x, y) = project(b, a)
        return hypot(x, y)
    }

    /** Compass bearing from [from] to [to], degrees clockwise from true north, 0 until 360. */
    fun bearingDegrees(from: LatLon, to: LatLon): Double {
        val (east, north) = project(to, from)
        return (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0
    }

    /**
     * The point that keeps the longest walk as short as possible: the centre of the smallest
     * circle around everyone. With two people it is the midpoint, so both walk the same distance.
     */
    fun meetingPoint(people: List<LatLon>): LatLon? {
        if (people.isEmpty()) return null
        val origin = LatLon(people.map { it.latitude }.average(), people.map { it.longitude }.average())
        val points = people.map { project(it, origin) }
        val (cx, cy) = smallestCircle(points)
        return unproject(cx, cy, origin)
    }

    /** East and north meters of [p] from [origin]. */
    private fun project(p: LatLon, origin: LatLon): Pair<Double, Double> {
        val north = Math.toRadians(p.latitude - origin.latitude) * EARTH_RADIUS_M
        val east = Math.toRadians(p.longitude - origin.longitude) * cos(Math.toRadians((p.latitude + origin.latitude) / 2)) * EARTH_RADIUS_M
        return east to north
    }

    private fun unproject(east: Double, north: Double, origin: LatLon): LatLon {
        val lat = origin.latitude + Math.toDegrees(north / EARTH_RADIUS_M)
        val lon = origin.longitude + Math.toDegrees(east / (EARTH_RADIUS_M * cos(Math.toRadians((lat + origin.latitude) / 2))))
        return LatLon(lat, lon)
    }

    private data class Circle(val x: Double, val y: Double, val r: Double) {
        fun contains(p: Pair<Double, Double>) = hypot(p.first - x, p.second - y) <= r + 1e-7
    }

    /** Welzl's algorithm, iterative. A fixed shuffle keeps the answer deterministic. */
    private fun smallestCircle(input: List<Pair<Double, Double>>): Pair<Double, Double> {
        val pts = input.shuffled(kotlin.random.Random(7))
        var c = Circle(pts[0].first, pts[0].second, 0.0)
        for (i in pts.indices) {
            if (c.contains(pts[i])) continue
            c = Circle(pts[i].first, pts[i].second, 0.0)
            for (j in 0 until i) {
                if (c.contains(pts[j])) continue
                c = twoPoint(pts[i], pts[j])
                for (k in 0 until j) {
                    if (!c.contains(pts[k])) c = threePoint(pts[i], pts[j], pts[k]) ?: c
                }
            }
        }
        return c.x to c.y
    }

    private fun twoPoint(a: Pair<Double, Double>, b: Pair<Double, Double>): Circle {
        val x = (a.first + b.first) / 2
        val y = (a.second + b.second) / 2
        return Circle(x, y, hypot(a.first - x, a.second - y))
    }

    private fun threePoint(a: Pair<Double, Double>, b: Pair<Double, Double>, c: Pair<Double, Double>): Circle? {
        val d = 2 * (a.first * (b.second - c.second) + b.first * (c.second - a.second) + c.first * (a.second - b.second))
        if (kotlin.math.abs(d) < 1e-12) return null
        val a2 = a.first * a.first + a.second * a.second
        val b2 = b.first * b.first + b.second * b.second
        val c2 = c.first * c.first + c.second * c.second
        val x = (a2 * (b.second - c.second) + b2 * (c.second - a.second) + c2 * (a.second - b.second)) / d
        val y = (a2 * (c.first - b.first) + b2 * (a.first - c.first) + c2 * (b.first - a.first)) / d
        return Circle(x, y, hypot(a.first - x, a.second - y))
    }

    /** Normalises an angle to -180..180, for turning the compass needle. */
    fun signedDegrees(value: Double): Double = ((value % 360 + 540) % 360) - 180

}
