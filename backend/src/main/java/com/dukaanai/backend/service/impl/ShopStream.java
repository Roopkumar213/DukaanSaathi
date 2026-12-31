package com.dukaanai.backend.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Display only answer text. Never expose reasoning, incomplete tool arguments or transaction plans. */
final class ShopStream {
    private static final Pattern START=Pattern.compile(
            "^\\s*\\{\\s*\"op\"\\s*:\\s*\"(?:advice|clarify)\"\\s*,\\s*\"answer\"\\s*:\\s*\"");
    private ShopStream() {}

    static JsonNode read(InputStream input,ObjectMapper mapper,Consumer<String> preview) throws IOException {
        var reader=new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        var content=new StringBuilder();
        int shown=0, bytes=0;
        String finish=null;
        for (String line;(line=reader.readLine())!=null;) {
            if ((bytes+=line.length())>512_000) throw new IOException("Oversized stream");
            if (!line.startsWith("data:")) continue;
            String data=line.substring(5).strip();
            if (data.equals("[DONE]")) break;
            if (data.isEmpty()) continue;
            var choice=mapper.readTree(data).at("/choices/0");
            if (choice.isMissingNode()) continue;
            if (choice.hasNonNull("finish_reason")) finish=choice.path("finish_reason").asText();
            String delta=choice.at("/delta/content").asText("");
            if (delta.isEmpty()) continue;
            content.append(delta);
            if (content.length()>16384) throw new IOException("Oversized answer");
            var start=START.matcher(content);
            if (!start.find()) continue;
            // Let Jackson decode escapes. A split escape, closing quote or partial surrogate waits for more.
            String fragment=content.substring(start.end());
            if (fragment.length()<shown+4) continue;
            try {
                String text=mapper.readValue("\""+fragment+"\"",String.class);
                if (text.length()>=shown+4 && !Character.isHighSurrogate(text.charAt(text.length()-1))) {
                    preview.accept(text);
                    shown=text.length();
                }
            } catch (com.fasterxml.jackson.core.JsonProcessingException incomplete) {
                // Only the final, fully parsed plan may enter history or invoke a tool.
            }
        }
        if (finish==null || content.isEmpty()) throw new EOFException("Incomplete assistant stream");
        var result=mapper.createObjectNode().put("finish_reason",finish);
        result.putObject("message").put("content",content.toString());
        return result;
    }
}
