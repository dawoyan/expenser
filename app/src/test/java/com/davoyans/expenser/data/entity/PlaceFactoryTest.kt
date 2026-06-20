package com.davoyans.expenser.data.entity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceFactoryTest {

    @Test
    fun create_trims_name_and_generates_normalized_key() {
        val place = PlaceFactory.create(name = "  Yerevan City  ")

        assertEquals("Yerevan City", place.name)
        assertEquals("YEREVANCITY", place.normalizedKey)
    }

    @Test(expected = IllegalArgumentException::class)
    fun create_rejects_blank_name() {
        PlaceFactory.create(name = "   ")
    }

    @Test
    fun normalized_key_falls_back_to_non_blank_value() {
        val place = PlaceFactory.create(name = "!!!")

        assertTrue(place.normalizedKey.isNotBlank())
    }
}
