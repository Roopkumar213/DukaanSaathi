package com.dukaanai.backend.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ShopStreamTest {
    private final ObjectMapper mapper=new ObjectMapper();
    private InputStream events(boolean complete,String... chunks) throws IOException {
        var body=new StringBuilder(": ping\n\n");
        for (var chunk:chunks) {
            var frame=mapper.createObjectNode();
            frame.putArray("choices").addObject().putObject("delta").put("reasoning_content","private").put("content",chunk);
            body.append("data: ").append(frame).append("\n\n");
        }
        if (complete) body.append("data: {\"choices\":[{\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n");
        return new ByteArrayInputStream(body.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Test void progressiveAnswerPreservesEscapesAndLanguage() throws Exception {
        var previews=new ArrayList<String>();
        String[] parts={"{\"op\":\"ad","vice\",\"answer\":\"Hey yaar","\\","nబాగున్నారా?","\"}"};
        var result=ShopStream.read(events(true,parts),mapper,previews::add);
        assertEquals(List.of("Hey yaar","Hey yaar\nబాగున్నారా?"),previews);
        assertEquals(String.join("",parts),result.at("/message/content").asText());
    }

    @Test void plansNeverAppearInPreview() throws Exception {
        var result=ShopStream.read(events(true,"{\"op\":\"sale\",\"items\":","[]}"),mapper,t->fail(t));
        assertEquals("stop",result.path("finish_reason").asText());
    }

    @Test void disconnectedStreamCannotReturnAnAction() throws Exception {
        assertThrows(EOFException.class,()->ShopStream.read(events(false,"{\"op\":\"confirm\"}"),mapper,t->fail(t)));
    }
}
