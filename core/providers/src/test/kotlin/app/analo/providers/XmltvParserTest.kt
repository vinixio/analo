package app.analo.providers

import app.analo.domain.catalog.ContentId
import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XmltvParserTest {
    private val now = XmltvParser.time("20261222120000 +0000")!!
    private val a = ContentId("xt:live:1")
    private val b = ContentId("xt:live:2")

    private fun parse(xml: String, wanted: Map<String, List<ContentId>> = mapOf("A.es" to listOf(a))) =
        XmltvParser.parse(StringReader(xml), wanted, now)

    @Test fun `reads times with and without offsets and prefers epoch attributes`() {
        assertEquals(now, XmltvParser.time("20261222130000 +0100"))
        assertEquals(now, XmltvParser.time("20261222120000"))
        assertEquals(now, XmltvParser.time("20261222070000 -0500"))
        assertEquals(1_000_000L, XmltvParser.time("20261222120000 +0000", "1000"))
        assertNull(XmltvParser.time("garbage"))
        assertNull(XmltvParser.time(null))
    }

    @Test fun `keeps only wanted channels and decodes entities and CDATA`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE tv SYSTEM "xmltv.dtd">
            <tv generator-info-name="x">
              <channel id="A.es"><display-name>A</display-name><icon src="http://x/logo.png"/></channel>
              <!-- a comment with <programme channel="A.es"> inside -->
              <programme start="20261222120000 +0000" stop="20261222130000 +0000" channel="A.es">
                <title lang="es">News &amp; Weather</title><desc><![CDATA[Today <b>live</b>]]></desc>
              </programme>
              <programme start="20261222130000 +0000" stop="20261222140000 +0000" channel="OTHER">
                <title>Ignored</title>
              </programme>
            </tv>"""
        val r = parse(xml)
        val programs = r.guide.byChannel.getValue(a)
        assertEquals(1, programs.size)
        assertEquals("News & Weather", programs[0].title)
        assertEquals("Today <b>live</b>", programs[0].description)
        assertEquals(2, r.programmesSeen)
        assertTrue(b !in r.guide.byChannel)
    }

    @Test fun `shared guide ids fan out and out of window or malformed programmes are dropped`() {
        val xml = """<tv>
            <programme start="20261222120000" stop="20261222130000" channel="A.es"><title>Now</title></programme>
            <programme start="20200101120000" stop="20200101130000" channel="A.es"><title>Old</title></programme>
            <programme start="20261222130000" stop="20261222120000" channel="A.es"><title>Backwards</title></programme>
            <programme start="20261222140000" stop="20261222150000" channel="A.es"><title>  </title></programme>
            <programme start="oops" stop="20261222150000" channel="A.es"><title>Bad</title></programme>
        </tv>"""
        val r = parse(xml, mapOf("A.es" to listOf(a, b)))
        assertEquals(listOf("Now"), r.guide.byChannel.getValue(a).map { it.title })
        assertEquals(listOf("Now"), r.guide.byChannel.getValue(b).map { it.title })
    }

    @Test fun `a truncated file keeps what was read`() {
        val xml = """<tv><programme start="20261222120000" stop="20261222130000" channel="A.es"><title>Now</title></programme>
            <programme start="20261222130000" stop="2026122214"""
        assertEquals(listOf("Now"), parse(xml).guide.byChannel.getValue(a).map { it.title })
    }

    @Test fun `empty wanted set reads nothing`() {
        assertTrue(parse("<tv/>", emptyMap()).guide.byChannel.isEmpty())
    }
}
