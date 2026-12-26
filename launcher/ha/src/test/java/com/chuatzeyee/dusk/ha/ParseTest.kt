package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParseTest {
    private fun states(body: String) = (parseStates(body) as Outcome.Ok).value

    @Test fun `states are read with the attributes the screen uses`() {
        val body = """[
          {"entity_id":"light.desk_lamp","state":"on","attributes":{"friendly_name":"Desk lamp","brightness":128}},
          {"entity_id":"climate.bedroom","state":"cool","attributes":{"temperature":24,"current_temperature":27.5,
             "target_temp_step":0.5,"min_temp":16,"max_temp":30}},
          {"entity_id":"sensor.hall_temperature","state":"26.4","attributes":{"device_class":"temperature","unit_of_measurement":"°C"}},
          {"entity_id":"light.all_lamps","state":"on","attributes":{"entity_id":["light.desk_lamp"]}},
          {"entity_id":"input_select.house_mode","state":"Night","attributes":{"options":["Home","Away","Night"]}},
          {"entity_id":"media_player.speaker","state":"playing","attributes":{"media_title":" A song "}}
        ]"""
        val all = states(body)
        assertEquals(6, all.size)
        val lamp = all[0]
        assertEquals("Desk lamp", lamp.name)
        assertEquals("light", lamp.domain)
        assertEquals(50, lamp.percent)
        assertFalse(lamp.isGroup)
        assertEquals(24.0, all[1].targetTemperature)
        assertEquals(27.5, all[1].currentTemperature)
        assertEquals(0.5, all[1].temperatureStep)
        assertEquals("temperature", all[2].deviceClass)
        assertEquals("°C", all[2].unit)
        assertEquals("Hall temperature", all[2].name)
        assertTrue(all[3].isGroup)
        assertEquals(listOf("Home", "Away", "Night"), all[4].options)
        assertEquals("A song", all[5].mediaTitle)
    }

    @Test fun `odd entries are left out and the rest is kept`() {
        val body = """[
          {"entity_id":"light.ok","state":"off"},
          {"entity_id":"no_dot","state":"on"},
          {"entity_id":"light.no_state"},
          {"state":"on"},
          {"entity_id":42,"state":"on"},
          "text", 7, null, [],
          {"entity_id":"switch.plug","state":"on","attributes":"not an object"},
          {"entity_id":"sensor.x","state":"1","attributes":{"friendly_name":"","brightness":"bright","options":[1,null,"a"]}}
        ]"""
        val all = states(body)
        assertEquals(listOf("light.ok", "switch.plug", "sensor.x"), all.map { it.id })
        assertEquals("Ok", all[0].name)
        assertEquals("X", all[2].name)
        assertNull(all[2].percent)
        assertEquals(listOf("a"), all[2].options)
    }

    @Test fun `answers that are not a list of states are a bad answer`() {
        for (body in listOf("", "   ", "not json", "{\"message\":\"x\"}", "[1,2", "<html></html>", "null", "\"text\"")) {
            assertEquals(body, Outcome.Fail(Problem.BAD_ANSWER), parseStates(body))
        }
        assertEquals(emptyList<Entity>(), states("[]"))
    }

    @Test fun `the api root is recognised by its message`() {
        assertTrue(looksLikeHomeAssistant(API_RUNNING))
        assertFalse(looksLikeHomeAssistant("<html>router</html>"))
        assertFalse(looksLikeHomeAssistant("{}"))
        assertFalse(looksLikeHomeAssistant("[]"))
        assertFalse(looksLikeHomeAssistant(""))
    }

    @Test fun `areas are read with their entities and the important label`() {
        val body = """
          {"areas":[{"id":"living_room","name":"Living room","entities":["light.sofa","fan.ceiling"]},
                    {"id":"study","name":null,"entities":[]}],
           "important":["lock.front_door"]}
        """
        val payload = (parseAreas(body) as Outcome.Ok).value
        assertEquals(listOf("Living room", "Study"), payload.areas.map { it.name })
        assertEquals(listOf("light.sofa", "fan.ceiling"), payload.areas[0].entityIds)
        assertEquals(setOf("lock.front_door"), payload.important)
    }

    @Test fun `odd areas are left out and a missing label list is empty`() {
        val body = """{"areas":[{"name":"No id"},{"id":""},"x",null,{"id":"a","entities":"nope"},{"id":"b","entities":[1,"light.x",null]}]}"""
        val payload = (parseAreas(body) as Outcome.Ok).value
        assertEquals(listOf("a", "b"), payload.areas.map { it.id })
        assertEquals(emptyList<String>(), payload.areas[0].entityIds)
        assertEquals(listOf("light.x"), payload.areas[1].entityIds)
        assertTrue(payload.important.isEmpty())
    }

    @Test fun `an areas answer of the wrong shape is a bad answer`() {
        for (body in listOf("", "[]", "{}", "{\"areas\":{}}", "TemplateError: nope", "{\"areas\":[")) {
            assertEquals(body, Outcome.Fail(Problem.BAD_ANSWER), parseAreas(body))
        }
    }

    @Test fun `the templates ask the server and name no entity of any home`() {
        for (template in listOf(AREAS_TEMPLATE, AREAS_TEMPLATE_BASIC)) {
            assertTrue(template.contains("areas()"))
            assertTrue(template.contains("area_entities(id)"))
            assertTrue(template.contains("to_json"))
            assertFalse(Regex("""\b(light|switch|lock|sensor|climate|fan)\.[a-z0-9_]+""").containsMatchIn(template))
        }
    }
}
