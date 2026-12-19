package com.kreativekoala.sketchly.billing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductIdsTest {

    @Test
    fun needsQuery_whenNothingLoaded() {
        assertTrue(ProductIds.needsQuery(emptyList()))
    }

    @Test
    fun needsQuery_whenOnlyOnePlanLoaded() {
        assertTrue(ProductIds.needsQuery(listOf(ProductIds.MONTHLY)))
        assertTrue(ProductIds.needsQuery(listOf(ProductIds.YEARLY)))
    }

    @Test
    fun noQuery_whenBothPlansLoaded() {
        assertFalse(ProductIds.needsQuery(listOf(ProductIds.YEARLY, ProductIds.MONTHLY)))
    }

    @Test
    fun needsQuery_ignoresUnrelatedProducts() {
        assertTrue(ProductIds.needsQuery(listOf("other.product", ProductIds.MONTHLY)))
    }
}
