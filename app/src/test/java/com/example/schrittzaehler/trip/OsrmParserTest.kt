package com.example.schrittzaehler.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class OsrmParserTest {
    private val coords = TestRoutes.equator()
    private val poly = Polyline.encode(coords)
    private val total = RoutePath(coords).totalMeters

    private fun json(steps: String, code: String = "Ok", extra: String = "") = """
        {"code":"$code","routes":[{"geometry":"$poly","legs":[{"steps":[$steps],"summary":"","weight":1,"duration":5,"distance":$total}],
        "weight_name":"routability","weight":1,"duration":5,"distance":$total}],
        "waypoints":[{"hint":"abc","location":[0.0,0.0],"name":"Start","distance":2.5},
                     {"hint":"def","location":[0.1,0.0],"name":"Ziel","distance":7.0}]$extra}
    """.trimIndent()

    private fun step(d: Double, mode: String, name: String) =
        """{"intersections":[{"out":0,"entry":[true],"bearings":[90],"location":[0.0,0.0]}],"driving_side":"right","geometry":"abc",
           "mode":"$mode","duration":1,"maneuver":{"bearing_after":0,"location":[0.0,0.0],"type":"depart"},
           "weight":1,"distance":$d,"name":"$name"}"""

    private fun ok(r: RouteResponse) = r as RouteResponse.Success

    @Test
    fun parsesRouteWithFerryAndStreets() {
        val s = listOf(step(4_000.0, "walking", "Hauptstraße"), step(3_000.0, "ferry", "Fähre Nord"), step(total - 7_000.0, "walking", "Am Hafen"))
        val r = ok(OsrmParser.parse(StringReader(json(s.joinToString(",")))))
        assertEquals(total, r.path.totalMeters, 1e-6)
        assertEquals(1, r.path.ferrySpans.size)
        assertEquals(4_000.0, r.path.ferrySpans[0].startM, 1.0)
        assertEquals(7_000.0, r.path.ferrySpans[0].endM, 1.0)
        assertEquals(listOf("Hauptstraße", "Am Hafen"), r.path.streets.map { it.name })
        assertEquals(7_000.0, r.path.streets[1].startM, 1.0)
        assertEquals(2.5, r.snapDistanceStartM, 0.0)
        assertEquals(7.0, r.snapDistanceEndM, 0.0)
        assertEquals(0.1, r.snappedEnd!!.lon, 1e-9)
    }

    @Test
    fun mergesRepeatedStreetNamesAndIgnoresEmptyOnes() {
        val s = listOf(step(2_000.0, "walking", "A"), step(2_000.0, "walking", "A"), step(2_000.0, "walking", ""), step(total - 6_000.0, "walking", "B"))
        val r = ok(OsrmParser.parse(StringReader(json(s.joinToString(",")))))
        assertEquals(listOf("A", "B"), r.path.streets.map { it.name })
    }

    @Test
    fun anyNonWalkingModeCountsAsNotWalkable() {
        val s = listOf(step(5_000.0, "walking", "x"), step(total - 5_000.0, "train", "Bahn"))
        val r = ok(OsrmParser.parse(StringReader(json(s.joinToString(",")))))
        assertEquals(total - 5_000.0, r.path.ferryMeters, 1.0)
    }

    @Test
    fun stepDistancesAreScaledToTheGeometry() {
        // Router meldet minimal andere Summen als unsere Haversine-Länge
        val s = listOf(step(5_000.0 * 1.002, "walking", "x"), step((total - 5_000.0) * 1.002, "ferry", "y"))
        val r = ok(OsrmParser.parse(StringReader(json(s.joinToString(",")))))
        assertEquals(5_000.0, r.path.ferrySpans[0].startM, 0.5)
        assertEquals(total, r.path.ferrySpans[0].endM, 0.5)
    }

    @Test
    fun noSegmentIsReportedAsFailure() {
        val r = OsrmParser.parse(StringReader("""{"code":"NoSegment","message":"Could not find a matching segment for coordinate 1"}"""))
        r as RouteResponse.Failure
        assertEquals("NoSegment", r.code)
        assertTrue(r.message!!.contains("coordinate 1"))
    }

    @Test
    fun noRouteIsReportedAsFailure() {
        val r = OsrmParser.parse(StringReader("""{"code":"NoRoute","routes":[],"waypoints":[]}"""))
        assertEquals("NoRoute", (r as RouteResponse.Failure).code)
    }

    @Test
    fun responseWithoutGeometryFails() {
        val r = OsrmParser.parse(StringReader("""{"code":"Ok","routes":[{"distance":1,"legs":[]}],"waypoints":[]}"""))
        assertEquals("KeineGeometrie", (r as RouteResponse.Failure).code)
    }

    @Test
    fun brokenGeometryFailsInsteadOfCrashing() {
        val r = OsrmParser.parse(StringReader("""{"code":"Ok","routes":[{"geometry":"_p~iF~ps|U_","distance":1,"legs":[]}],"waypoints":[]}"""))
        assertEquals("UngueltigeGeometrie", (r as RouteResponse.Failure).code)
    }

    @Test
    fun onlyTheFirstRouteIsUsed() {
        val s = step(total, "walking", "Eins")
        val body = """{"code":"Ok","routes":[
            {"geometry":"$poly","distance":$total,"legs":[{"steps":[$s]}]},
            {"geometry":"$poly","distance":$total,"legs":[{"steps":[${step(total, "ferry", "Zwei")}]}]}],"waypoints":[]}"""
        val r = ok(OsrmParser.parse(StringReader(body)))
        assertEquals(0.0, r.path.ferryMeters, 1e-9)
        assertNotNull(r.path.streets.firstOrNull())
    }

    @Test
    fun codecRoundTripKeepsEverything() {
        val s = listOf(step(4_000.0, "walking", "Straße des 17. Juni"), step(3_000.0, "ferry", "x"), step(total - 7_000.0, "walking", "Müllerweg"))
        val stored = ok(OsrmParser.parse(StringReader(json(s.joinToString(","))))).route
        val back = RouteCodec.decode(RouteCodec.encode(stored))
        assertEquals(stored.polyline, back.polyline)
        assertEquals(stored.ferrySpans, back.ferrySpans)
        assertEquals(stored.streets, back.streets)
        assertEquals(stored.toPath().totalMeters, back.toPath().totalMeters, 1e-9)
    }
}
