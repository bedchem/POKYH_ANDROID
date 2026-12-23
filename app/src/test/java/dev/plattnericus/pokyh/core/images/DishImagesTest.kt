package dev.plattnericus.pokyh.core.images

import org.junit.Assert.assertEquals
import org.junit.Test

class DishImagesTest {
    private val own = "https://api.pokyh.com/dishes/abc/image"

    @Test
    fun `own photos are asked for in the size they are drawn`() {
        assertEquals("$own?w=192", DishImages.url(own, DishImages.PLATE))
        assertEquals("$own?v=1795627416599&w=192", DishImages.url("$own?v=1795627416599", DishImages.PLATE))
        assertEquals("$own?v=1", DishImages.url("$own?v=1", 1000))
    }

    @Test
    fun `other photos are left as they are`() {
        assertEquals("https://www.example.org/m.jpg?v=1", DishImages.url("https://www.example.org/m.jpg?v=1", DishImages.PLATE))
    }
}
