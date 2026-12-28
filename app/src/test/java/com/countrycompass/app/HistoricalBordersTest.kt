package com.countrycompass.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.countrycompass.app.data.AtlasData
import com.countrycompass.app.data.AtlasRepository
import com.countrycompass.app.data.MapSnapshot
import com.countrycompass.app.map.EqualEarth
import com.countrycompass.app.map.MapShape
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Checks who holds which place at every stop of the time slider against the historical record. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HistoricalBordersTest {

    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private val data: AtlasData = runBlocking { AtlasRepository.load(assets) }
    private val past: List<MapSnapshot> = data.snapshots.filter { !it.isCurrent }

    private fun MapSnapshot.shapeAt(lon: Double, lat: Double): MapShape? {
        val xy = FloatArray(2)
        EqualEarth.project(lon, lat, xy, 0)
        return world.shapeAt(xy[0], xy[1]) ?: world.others.firstOrNull { it.contains(xy[0], xy[1]) }
    }

    private class Place(val name: String, val lon: Double, val lat: Double, val owners: Map<Int, String>)

    /** "Place lon lat | 1900=AAA 1914=BBB ..." where a stop that is left out keeps the owner before it. */
    private fun place(line: String): Place {
        val (where, timeline) = line.split("|")
        val parts = where.trim().split(Regex("\\s+"))
        val changes = timeline.trim().split(" ").associate { it.substringBefore("=").toInt() to it.substringAfter("=") }
        var owner = ""
        val owners = past.associate { s -> owner = changes[s.year] ?: owner; s.year to owner }
        return Place(parts.dropLast(2).joinToString(" "), parts[parts.size - 2].toDouble(), parts.last().toDouble(), owners)
    }

    private val places = """
        Paris 2.4 48.8 | 1900=FRA
        Strasbourg 7.6 48.6 | 1900=DEU 1920=FRA
        Bern 7.45 46.95 | 1900=CHE
        Vienna 16.2 48.2 | 1900=AUH 1920=AUT 1938=DEU 1945=AUT
        Budapest 19.2 47.4 | 1900=AUH 1920=HUN
        Prague 14.5 50.0 | 1900=AUH 1920=CSK 1994=CZE
        Karlovy Vary 12.8 50.2 | 1900=AUH 1920=CSK 1938=DEU 1945=CSK 1994=CZE
        Kosice 21.2 48.75 | 1900=AUH 1920=CSK 1938=HUN 1945=CSK 1994=SVK
        Uzhhorod 22.9 48.4 | 1900=AUH 1920=CSK 1945=SUN 1994=UKR
        Zagreb 16.0 45.7 | 1900=AUH 1920=YUG 1994=HRV
        Ljubljana 14.6 46.0 | 1900=AUH 1920=YUG 1994=SVN
        Pula 13.95 45.0 | 1900=AUH 1920=ITA 1960=YUG 1994=HRV
        Trento 11.1 46.1 | 1900=AUH 1920=ITA
        Sarajevo 18.4 43.9 | 1900=BIH 1914=AUH 1920=YUG 1994=BIH
        Belgrade 20.6 44.6 | 1900=SRB 1920=YUG 1994=SRB
        Novi Sad 19.8 45.4 | 1900=AUH 1920=YUG 1994=SRB
        Skopje 21.5 41.9 | 1900=OTT 1914=SRB 1920=YUG 1994=MKD
        Dragash 20.65 42.0 | 1900=OTT 1914=SRB 1920=YUG 1994=SRB 2010=KOS
        Podgorica 19.2 42.5 | 1900=MNE 1920=YUG 1994=SRB 2010=MNE
        Tirana 19.9 41.3 | 1900=OTT 1914=ALB
        Athens 23.8 38.1 | 1900=GRC
        Thessaloniki 23.1 40.7 | 1900=OTT 1914=GRC
        Rhodes 27.95 36.2 | 1900=OTT 1914=ITA 1960=GRC
        Sofia 23.4 42.6 | 1900=BGR
        Dobrich 27.8 43.6 | 1900=BGR 1914=ROU 1945=BGR
        Bucharest 26.1 44.5 | 1900=ROU
        Cluj 23.6 46.8 | 1900=AUH 1920=ROU
        Chisinau 28.8 47.0 | 1900=RUE 1920=ROU 1945=SUN 1994=MDA
        Warsaw 21.0 52.1 | 1900=RUE 1920=POL
        Krakow 20.0 50.0 | 1900=AUH 1920=POL
        Poznan 16.9 52.3 | 1900=DEU 1920=POL
        Wroclaw 17.0 51.1 | 1900=DEU 1945=POL
        Kaliningrad 21.0 54.65 | 1900=DEU 1945=SUN 1994=RUS
        Lviv 24.0 49.8 | 1900=AUH 1920=POL 1945=SUN 1994=UKR
        Brest 24.0 52.2 | 1900=RUE 1920=POL 1945=SUN 1994=BLR
        Vilnius 25.3 54.6 | 1900=RUE 1920=POL 1945=SUN 1994=LTU
        Kaunas 23.9 54.95 | 1900=RUE 1920=LTU 1945=SUN 1994=LTU
        Riga 24.4 56.8 | 1900=RUE 1920=LVA 1945=SUN 1994=LVA
        Tallinn 24.9 59.2 | 1900=RUE 1920=EST 1945=SUN 1994=EST
        Helsinki 25.0 60.4 | 1900=FIN
        Vyborg 28.9 60.8 | 1900=FIN 1945=SUN 1994=RUS
        Moscow 37.6 55.7 | 1900=RUE 1920=SUN 1994=RUS
        Minsk 27.6 53.8 | 1900=RUE 1920=SUN 1994=BLR
        Kyiv 30.4 50.3 | 1900=RUE 1920=SUN 1994=UKR
        Simferopol 34.1 45.1 | 1900=RUE 1920=SUN 1994=UKR
        Tbilisi 44.9 41.8 | 1900=RUE 1920=GEO 1930=SUN 1994=GEO
        Baku 49.4 40.4 | 1900=RUE 1920=SUN 1994=AZE
        Yerevan 44.5 40.3 | 1900=RUE 1920=SUN 1994=ARM
        Kars 43.0 40.6 | 1900=RUE 1920=OTT 1930=TUR
        Almaty 76.9 43.6 | 1900=RUE 1920=SUN 1994=KAZ
        Tashkent 69.3 41.2 | 1900=RUE 1920=SUN 1994=UZB
        Kyzyl 94.4 51.7 | 1900=CHN 1914=RUE 1920=SUN 1930=TYV 1945=SUN 1994=RUS
        Yuzhno-Sakhalinsk 142.7 47.2 | 1900=RUE 1914=JPN 1945=SUN 1994=RUS
        Berlin East 13.6 52.5 | 1900=DEU 1960=DDR 1994=DEU
        Munich 11.6 48.2 | 1900=DEU 1960=FRG 1994=DEU
        Oslo 10.8 60.1 | 1900=NOR
        Stockholm 17.8 59.4 | 1900=SWE
        Reykjavik -20.5 64.3 | 1900=ISL
        Dublin -6.8 53.3 | 1900=GBR 1930=IRL
        London -0.3 51.6 | 1900=GBR
        Valletta 14.44 35.88 | 1900=MLT
        Ankara 32.8 39.9 | 1900=OTT 1930=TUR
        Antakya 36.2 36.3 | 1900=OTT 1920=SYR 1945=TUR
        Damascus 36.5 33.6 | 1900=OTT 1920=SYR
        Beirut 35.7 33.8 | 1900=OTT 1920=LBN
        Baghdad 44.4 33.2 | 1900=OTT 1920=IRQ
        Amman 36.1 31.9 | 1900=OTT 1920=JOR
        Tel Aviv 34.9 32.0 | 1900=OTT 1920=PSE 1960=ISR
        Nablus 35.25 32.2 | 1900=OTT 1920=PSE 1960=JOR 1994=PSE
        Riyadh 46.7 24.7 | 1900=JSH 1914=SAU
        Mecca 40.0 21.5 | 1900=OTT 1920=HEJ 1930=SAU
        Sanaa 44.2 15.4 | 1900=OTT 1920=YEM
        Mukalla 49.0 15.0 | 1900=ADN 1994=YEM
        Muscat 58.0 23.3 | 1900=OMN
        Doha 51.3 25.3 | 1900=QAT
        Tehran 51.4 35.6 | 1900=IRN
        Kabul 69.1 34.4 | 1900=AFG
        Delhi 77.2 28.5 | 1900=IND
        Lahore 74.2 31.4 | 1900=IND 1960=PAK
        Dhaka 90.4 23.9 | 1900=IND 1960=PAK 1994=BGD
        Mandalay 96.2 21.9 | 1900=IND 1938=MMR
        Colombo 80.1 6.9 | 1900=LKA
        Kathmandu 85.3 27.7 | 1900=NPL
        Thimphu 89.7 27.4 | 1900=BTN
        Bangkok 100.6 13.9 | 1900=THA
        Siem Reap 103.8 13.5 | 1900=THA 1914=KHM
        Vientiane 103.0 18.3 | 1900=LAO
        Hanoi 105.6 21.0 | 1900=VNM
        Saigon 106.6 10.9 | 1900=VNM 1960=VNS 1994=VNM
        Kuala Lumpur 101.8 3.2 | 1900=MYS
        Kota Bharu 102.1 5.7 | 1900=THA 1914=MYS
        Sibu 112.0 2.2 | 1900=SRW 1994=MYS
        Jakarta 106.9 -6.4 | 1900=IDN
        Jayapura inland 139.0 -4.0 | 1900=IDN 1960=NNG 1994=IDN
        Dili 125.7 -8.7 | 1900=TLS
        Manila 121.1 14.8 | 1900=PHL
        Beijing 116.4 39.9 | 1900=CHN
        Harbin 126.6 45.7 | 1900=CHN 1938=MCK 1945=CHN
        Lhasa 91.1 29.7 | 1900=CHN 1914=TIB 1960=CHN
        Ulaanbaatar 106.9 47.9 | 1900=CHN 1914=MNG
        Taipei 121.4 24.9 | 1900=TWN
        Seoul 127.0 37.4 | 1900=KOR
        Pyongyang 125.9 39.1 | 1900=KOR 1945=PRK
        Tokyo 139.5 35.8 | 1900=JPN
        Rabat -6.5 33.7 | 1900=MAR
        Tetouan -5.4 35.4 | 1900=MAR 1914=SMO 1960=MAR
        Dakhla inland -14.5 23.5 | 1900=ESH
        Algiers 3.1 36.5 | 1900=DZA
        Tunis 10.0 36.6 | 1900=TUN
        Tripoli 13.2 32.6 | 1900=OTT 1914=LBY
        Cairo 31.3 29.9 | 1900=EGY
        Khartoum 32.7 15.5 | 1900=SDN
        Juba 31.5 5.0 | 1900=SDN
        Asmara 38.9 15.4 | 1900=ERI 1960=ETH 1994=ERI
        Addis Ababa 38.8 9.0 | 1900=ETH
        Mogadishu 45.2 2.3 | 1900=SOM
        Hargeisa 44.1 9.6 | 1900=SOL 1960=SOM 1994=SOL
        Kismayo inland 42.2 0.2 | 1900=KEN 1930=SOM
        Dakar inland -16.5 14.7 | 1900=SEN
        Bamako -7.9 12.7 | 1900=MLI
        Ouagadougou -1.5 12.4 | 1900=MLI 1920=BFA 1938=CIV 1960=BFA
        Niamey 2.2 13.6 | 1900=FSH 1914=NER
        Abidjan -4.1 5.6 | 1900=CIV
        Accra -0.2 5.8 | 1900=GHA
        Ho 0.45 6.6 | 1900=TGO 1920=BTG 1960=GHA
        Lome 1.2 6.4 | 1900=TGO
        Cotonou 2.4 6.6 | 1900=BEN
        Lagos 3.5 6.8 | 1900=NGA
        Yaounde 11.5 3.9 | 1900=CMR
        Buea 9.3 4.3 | 1900=CMR 1920=BCM 1994=CMR
        Bangui 18.5 4.5 | 1900=COG 1914=CAF
        Ndjamena 15.3 12.1 | 1900=COG 1914=TCD
        Lambarene 10.2 -0.7 | 1900=GAB
        Brazzaville 15.1 -4.1 | 1900=COG
        Kinshasa 15.6 -4.6 | 1900=COD
        Kigali 30.0 -1.9 | 1900=TZA 1920=RWA
        Gitega 29.9 -3.4 | 1900=TZA 1920=BDI
        Dodoma 35.7 -6.2 | 1900=TZA
        Nairobi 36.8 -1.3 | 1900=KEN
        Kampala 32.5 0.5 | 1900=UGA
        Lusaka 28.3 -15.4 | 1900=ZMB
        Harare 31.0 -17.8 | 1900=ZWE
        Lilongwe 33.8 -14.0 | 1900=MWI
        Windhoek 17.1 -22.6 | 1900=NAM
        Gaborone 25.7 -24.6 | 1900=BWA
        Cape Town 18.8 -33.8 | 1900=ZAF
        Pretoria 28.2 -25.7 | 1900=TRV 1914=ZAF
        Bloemfontein 26.2 -29.1 | 1900=OFS 1914=ZAF
        Durban inland 30.8 -29.7 | 1900=NTL 1914=ZAF
        Maseru 28.23 -29.61 | 1900=LSO
        Antananarivo 47.5 -18.9 | 1900=MDG
        Ottawa -75.7 45.4 | 1900=CAN
        Gander -54.7 48.9 | 1900=NFL 1960=CAN
        Washington -77.3 38.9 | 1900=USA
        Anchorage -149.5 61.5 | 1900=USA
        Mexico City -99.1 19.4 | 1900=MEX
        Havana -82.3 22.9 | 1900=CUB
        Panama City -79.6 9.1 | 1900=COL 1914=PAN
        Bogota -74.1 4.7 | 1900=COL
        Rio Branco -67.8 -9.9 | 1900=BOL 1914=BRA
        Brasilia -47.9 -15.8 | 1900=BRA
        Filadelfia -60.0 -22.3 | 1900=PRY
        Northern Chaco -60.5 -20.8 | 1900=BOL 1938=PRY
        Salla 30.3 66.9 | 1900=FIN 1945=SUN 1994=RUS
        Olsztyn 20.5 53.8 | 1900=DEU 1945=POL
        Zalishchyky 25.4 48.8 | 1900=AUH 1920=POL 1945=SUN 1994=UKR
        Lodwar 35.6 3.1 | 1900=UGA 1930=KEN
        Keta inland 0.75 6.0 | 1900=GHA
        Upper Pastaza -76.0 -2.6 | 1900=ECU 1945=PER
        Tacna -70.2 -17.9 | 1900=CHL 1930=PER
        Lima -76.8 -12.0 | 1900=PER
        Canberra 149.1 -35.3 | 1900=AUS
        Port Moresby 147.3 -9.3 | 1900=PNG
        Lae 146.8 -6.6 | 1900=GNG 1920=PNG
        Wellington 175.2 -41.0 | 1900=NZL
        Nuuk -50.5 64.5 | 1900=GRL
    """.trimIndent().lines().map(::place)

    @Test
    fun everyPlaceBelongsToTheRightCountryAtEveryStop() {
        val wrong = places.flatMap { p ->
            past.mapNotNull { s ->
                val found = s.shapeAt(p.lon, p.lat)?.code ?: "sea"
                if (found == p.owners[s.year]) null
                else "${s.year} ${p.name}: expected ${p.owners[s.year]}, map has $found"
            }
        }
        assertTrue("${wrong.size} wrong owners:\n${wrong.joinToString("\n")}", wrong.isEmpty())
    }

    /** Countries that had not yet become separate at a recent stop, so they cannot be on its map. */
    private val notYetSeparate = mapOf(
        1994 to setOf("SSD", "MNE"),
        2000 to setOf("SSD", "MNE"),
        2010 to setOf("SSD"),
    )

    @Test
    fun recentStopsShowEveryCountryThatExisted() {
        notYetSeparate.forEach { (year, absent) ->
            val codes = past.first { it.year == year }.world.covered.map { it.code }.toSet()
            assertEquals("$year is missing countries", data.byCode.keys - absent, codes)
        }
    }

    @Test
    fun landNeverVanishesFromTheMap() {
        val holes = past.flatMap { s ->
            data.world.shapes.filter { shape ->
                shape.contains(shape.labelX, shape.labelY) &&
                    s.world.shapes.none { it.contains(shape.labelX, shape.labelY) }
            }.map { "${s.year}: sea where ${it.code} is" }
        }
        assertTrue("land missing from the map:\n${holes.joinToString("\n")}", holes.isEmpty())
    }

    @Test
    fun everyShapeOnTheMapHasAName() {
        val unnamed = past.flatMap { s ->
            s.world.shapes.filter { s.names[it.code].isNullOrBlank() }.map { "${s.year}: ${it.code}" }
        }
        assertTrue("shapes without a name: $unnamed", unnamed.isEmpty())
    }

    @Test
    fun formerStatesAppearOnlyWhileTheyExisted() {
        fun stops(code: String) = past.filter { it.world.byCode.containsKey(code) }.map { it.year }
        assertEquals(listOf(1900, 1914), stops("AUH"))
        assertEquals(listOf(1900, 1914), stops("RUE"))
        assertEquals(listOf(1900, 1914, 1920), stops("OTT"))
        assertEquals(listOf(1920, 1930, 1938, 1945, 1960), stops("SUN"))
        assertEquals(listOf(1920, 1930, 1938, 1945, 1960), stops("CSK"))
        assertEquals(listOf(1920, 1930, 1938, 1945, 1960), stops("YUG"))
        assertEquals(listOf(1960), stops("DDR"))
        assertEquals(listOf(1960), stops("FRG"))
    }

    @Test
    fun namesFollowTheDate() {
        fun name(year: Int, code: String) = past.first { it.year == year }.names[code]
        assertEquals("Soviet Union", name(1930, "SUN"))
        assertEquals("Persia", name(1930, "IRN"))
        assertEquals("Iran", name(1938, "IRN"))
        assertEquals("Siam", name(1938, "THA"))
        assertEquals("Gold Coast (UK)", name(1938, "GHA"))
        assertEquals("Ghana", name(1960, "GHA"))
        assertEquals("Zaire", name(1994, "COD"))
        assertEquals("DR Congo", name(2000, "COD"))
        assertEquals("British India", name(1938, "IND"))
        assertEquals("India", name(1960, "IND"))
    }

    @Test
    fun namesAndRulersDoNotRunAheadOfTheirTime() {
        fun check(code: String, vararg expected: Pair<Int, String>) = expected.mapNotNull { (year, name) ->
            val found = past.first { it.year == year }.names[code]
            if (found == name) null else "$year $code: expected $name, map has $found"
        }
        val union = "Yugoslavia (Serbia and Montenegro)"
        val wrong = check("SRB", 1900 to "Serbia", 1914 to "Serbia", 1994 to union, 2000 to union, 2010 to "Serbia") +
            check("COG", 1900 to "French Congo (France)", 1914 to "Middle Congo (France)", 1945 to "Middle Congo (France)", 1960 to "Congo") +
            check("TCD", 1914 to "Chad (France)", 1945 to "Chad (France)", 1960 to "Chad") +
            check("YEM", 1920 to "Yemen", 1945 to "Yemen", 1960 to "Yemen", 1994 to "Yemen") +
            check("PYF", 1900 to "French Oceania", 1945 to "French Oceania", 1960 to "French Polynesia") +
            check("HMD", 1900 to "Heard Island (UK)", 1945 to "Heard Island (UK)", 1960 to "Heard Island (Australia)") +
            check("NFK", 1900 to "Norfolk Island (UK)", 1914 to "Norfolk Island (Australia)")
        assertTrue("names wrong for their date:\n${wrong.joinToString("\n")}", wrong.isEmpty())
    }
}
