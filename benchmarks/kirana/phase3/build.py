"""Compile benchmark-only overrides outside the application checkout."""
import pathlib, sys, shutil, subprocess

src = pathlib.Path(__file__).resolve().parents[3] / "backend"
out = pathlib.Path(sys.argv[1]).resolve()
out.mkdir(parents=True, exist_ok=False)
shutil.copyfile(src / "pom.xml", out / "pom.xml")
shutil.copytree(src / "src/main", out / "src/main")
base = out / "src/main/java/com/dukaanai/backend"
p = base / "service/ShopIntent.java"
s = p.read_text(encoding="utf8")
if "--phase5" in sys.argv:
    # Observe only the chosen action and attempt metadata. Never persist model reasoning.
    s = s.replace("return resolveReferences(select(input), context);", """
        var trace = mapper.createObjectNode().put("current",question);
        trace.putArray("attempts");
        JsonNode result = resolveReferences(select(input, trace), context);
        trace.put("operation",result.path("op").asText()).put("providerModel",sarvam.model());
        try {
            synchronized (ShopIntent.class) {
                java.nio.file.Files.writeString(java.nio.file.Path.of("turns.jsonl"), trace + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
            }
        } catch (java.io.IOException ex) { throw new IllegalStateException(ex); }
        return result;
    """).replace("JsonNode select(ObjectNode input)", "JsonNode select(ObjectNode input, ObjectNode trace)")
    s = s.replace("            try {\n                JsonNode choice = sarvam.shopCompletion",
                  """            var event = trace.withArray("attempts").addObject().put("reason",reason);
            try {
                JsonNode choice = sarvam.shopCompletion""").replace(
        'if ("length".equals(choice', 'event.put("finish",choice.path("finish_reason").asText()); if ("length".equals(choice')
    assert "turns.jsonl" in s
    s = s.replace('if (!ex.getStatusCode()', 'event.put("http",ex.getStatusCode().value()); if (!ex.getStatusCode()')
    s = s.replace('catch (ResourceAccessException unavailable) {', 'catch (ResourceAccessException unavailable) { event.put("io",unavailable.getMostSpecificCause().getClass().getSimpleName());')
    assert "var event" in s
else:
    s = (
        s[: s.index("        return resolveReferences(select(input), context);")]
        + """        var messages = mapper.createArrayNode();
        messages.addObject().put("role", "system").put("content", INSTRUCTIONS);
        messages.addObject().put("role", "user").put("content", input.toString());
        try {
            var answer=org.springframework.web.client.RestClient.create().post()
                .uri("http://127.0.0.1:18937/plan").contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(messages).retrieve().body(JsonNode.class);
            return answer;
        } catch (Exception e) {return null;}
    }

"""
        + s[s.index("    public record Snapshot") :]
    )
p.write_text(s, encoding="utf8")
p = base / "websocket/VoiceSessionHandler.java"
s = p.read_text(encoding="utf8")
s = s.replace(
    "if (routeIntent(ctx,text,voice)) return;",
    """if (routeIntent(ctx,text,voice)) return;
            if (ctx != null) {
                reply(ctx, "No supported plan", null, voice);
                return;
            }""",
)
s = s.replace(
    'if (!"en-IN".equals(SarvamAIService.locale(ctx.language))) {', "if (false) {"
)
s = s.replace("&& sarvam.configured()", "")
s = s.replace(
    "if (enabled()) {\n            if (routeIntent",
    "if (ctx!=null) {\n            if (routeIntent",
)
if "--phase5g" in sys.argv:
    s=s.replace("&& node.has(\"turn\") && enabled()", '&& node.has("turn") && enabled() && !"1".equals(System.getenv("KIRANA_FORCE_LOCAL"))')
    s=s.replace('text=sarvam.localEnabled() ? sarvam.transcribe', 'text="1".equals(System.getenv("KIRANA_FORCE_LOCAL")) ? "" : sarvam.localEnabled() ? sarvam.transcribe')
    assert s.count("KIRANA_FORCE_LOCAL")==2
assert "No supported plan" in s
p.write_text(s, encoding="utf8")
subprocess.run(
    [str(pathlib.Path(sys.argv[2]).resolve()), "-q", "-DskipTests", "package"],
    cwd=out,
    check=True,
)
