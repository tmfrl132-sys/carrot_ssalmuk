package com.ssalmuk.card

import com.ssalmuk.card.domain.ClaudeParser
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ClaudeRequestTest {
    @Test fun requestBodyHasSchemaAndFallback() {
        val p = ClaudeParser.buildParams("원문", "claude-opus-5-5", LocalDate.of(2026, 12, 1))
        val mapper = Class.forName("com.anthropic.core.ObjectMappers").getMethod("jsonMapper").invoke(null)
        val body = mapper.javaClass.getMethod("writeValueAsString", Any::class.java).invoke(mapper, p._body()) as String
        println(body.take(1500))
        val headers = p._headers().values("anthropic-beta")
        assertTrue(body.contains("\"output_config\""))
        assertTrue(body.contains("\"format\""))
        assertTrue(body.contains("\"additionalProperties\":false"))
        assertTrue(body.contains("\"fallbacks\":\"default\""))
        assertTrue(headers.contains("server-side-fallback-2026-07-01"))
    }
}
