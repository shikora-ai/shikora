package app.shikora.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RealtimeEndpointTest {
    @Test
    fun `azure keeps only the host of the pasted address`() {
        val expected = "https://my-resource.openai.azure.com/openai/v1/realtime?model=my-voice"
        listOf(
            "https://my-resource.openai.azure.com",
            "https://my-resource.openai.azure.com/",
            " https://my-resource.openai.azure.com/openai/v1?x=1 ",
        ).forEach { pasted ->
            assertEquals(expected, RealtimeEndpoint.azure(pasted, "key", "my-voice")?.url.toString())
        }
    }

    @Test
    fun `azure rejects addresses that would expose the key`() {
        assertNull(RealtimeEndpoint.azure("http://my-resource.openai.azure.com", "key", "m"))
        assertNull(RealtimeEndpoint.azure("not an address", "key", "m"))
    }
}
