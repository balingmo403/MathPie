import com.mathhelp.app.geometry.*;
import com.mathhelp.app.data.remote.ChatCompletionResponse;
import com.squareup.moshi.Moshi;
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory;
import java.util.*;

/** Desktop regression against the compiled production Kotlin protocol and request classes. */
class CheckGeometryProtocol {
    public static void main(String[] args) throws Exception {
        var protocol = GeometryProtocol.INSTANCE;
        require(VisionEndpoint.INSTANCE.validate("https://vision.example/v1", "vision-id", false)
            .toString().equals("https://vision.example/v1/"), "normalize compatible base URL");
        rejectEndpoint("", "vision-id", false);
        rejectEndpoint("https://vision.example/v1/", "", false);
        rejectEndpoint("invalid-host", "vision-id", false);
        rejectEndpoint("http://vision.example/v1/", "vision-id", false);
        rejectEndpoint("https://user:secret@vision.example/v1/", "vision-id", false);
        rejectEndpoint("https://vision.example/v1/?api_key=secret", "vision-id", false);
        rejectEndpoint("https://vision.example/v1/chat/completions", "vision-id", false);
        require(VisionEndpoint.INSTANCE.validate("http://127.0.0.1:8000/v1/", "self-host", true)
            .host().equals("127.0.0.1"), "debug self-hosted endpoint");
        require(VisionEndpoint.INSTANCE.networkError(new java.net.UnknownHostException()).contains("网络"), "DNS hint");
        require(VisionEndpoint.INSTANCE.networkError(new java.net.SocketTimeoutException()).contains("超时"), "timeout hint");
        require(VisionEndpoint.INSTANCE.networkError(new java.net.ConnectException()).contains("连接"), "connection hint");
        require(VisionEndpoint.INSTANCE.networkError(new javax.net.ssl.SSLException("test")).contains("证书"), "TLS hint");
        require(VisionEndpoint.INSTANCE.networkError(new java.io.IOException("test")).contains("重试"), "disconnect hint");
        String triangle = """
            {"question":"三角形ABC中，AB=AC，∠A=40°。","target":"求∠B",
             "conditions":[{"statement":"AB=AC","evidence":"text"},{"statement":"∠A=40°","evidence":"marker"}],
             "uncertain":["BC上字迹模糊，不确定是否为中点标记"]}
            """;
        var recognized = protocol.parse(triangle);
        require(recognized.getConditions().size() == 2, "condition parsing");
        require(recognized.editableText().contains("禁止直接作为已知条件"), "uncertainty remains explicit");
        require(protocol.parse("```json\n" + triangle + "\n```").equals(recognized), "fenced response");
        reject(triangle.replace("\"marker\"", "\"appearance\""), "inferred appearance is not evidence");
        reject(triangle.replace("\"求∠B\"", "\"\""), "empty target");
        reject(triangle.substring(0, triangle.length() - 5), "truncated JSON");
        reject("{\"question\":\"图\",\"target\":\"求角\"}", "missing structured conditions");
        reject(triangle.replace("\"conditions\":[", "\"conditions\":null,\"ignored\":["), "null conditions");
        for (var stage : SchoolStage.values()) {
            String prompt = protocol.recognitionPrompt(stage);
            require(prompt.contains(stage.getLabel()), "recognition stage");
            require(prompt.contains("投影相交不等于空间相交"), "solid geometry constraint");
            String solve = protocol.solverQuestion(stage, recognized.editableText());
            require(solve.contains(stage.getGuidance()), "stage guidance");
            require(solve.contains("未运行符号或形式化证明"), "no fake verification");
        }
        var moshi = new Moshi.Builder().addLast(new KotlinJsonAdapterFactory()).build();
        var message = new VisionMessage("user", List.of(
            Map.of("type", "text", "text", protocol.recognitionPrompt(SchoolStage.HIGH)),
            Map.of("type", "image_url", "image_url", Map.of("url", "data:image/jpeg;base64,AA=="))
        ));
        var requestObject = new VisionRequest("test-vision", List.of(message), .1, 4096, false);
        String request = moshi.adapter(VisionRequest.class).toJson(requestObject);
        require(request.contains("\"max_tokens\":4096"), "OpenAI token field");
        require(request.contains("data:image/jpeg;base64,AA=="), "image_url content retained");
        require(!request.contains("apiKey") && !request.contains("Authorization"), "no credentials in payload");
        String responseJson = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":"
            + moshi.adapter(String.class).toJson(triangle) + "}}]}";
        var response = moshi.adapter(ChatCompletionResponse.class).fromJson(responseJson);
        require(protocol.parse(response.getChoices().get(0).getMessage().getContent()).equals(recognized),
            "vision response reaches structured parser");
        var status = new java.util.concurrent.atomic.AtomicInteger(200);
        var seenPath = new java.util.concurrent.atomic.AtomicReference<String>();
        var seenBody = new java.util.concurrent.atomic.AtomicReference<String>();
        var seenAuthorization = new java.util.concurrent.atomic.AtomicReference<String>();
        var server = com.sun.net.httpserver.HttpServer.create(
            new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            seenPath.set(exchange.getRequestURI().getPath());
            seenAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            seenBody.set(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            byte[] bytes = responseJson.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), bytes.length);
            try (var stream = exchange.getResponseBody()) { stream.write(bytes); }
        });
        server.start();
        var client = new okhttp3.OkHttpClient.Builder().build();
        try {
            var api = new retrofit2.Retrofit.Builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/")
                .client(client).addConverterFactory(retrofit2.converter.moshi.MoshiConverterFactory.create(moshi))
                .build().create(GeometryVisionApi.class);
            ChatCompletionResponse actual = kotlinx.coroutines.BuildersKt.runBlocking(
                kotlin.coroutines.EmptyCoroutineContext.INSTANCE,
                (scope, continuation) -> api.recognize("Bearer local-test", requestObject, continuation));
            require(protocol.parse(actual.getChoices().get(0).getMessage().getContent()).equals(recognized),
                "production Retrofit API end-to-end");
            require(seenPath.get().equals("/v1/chat/completions"), "compatible URL path");
            require(seenAuthorization.get().equals("Bearer local-test"), "authorization header");
            require(seenBody.get().equals(request), "serialized body on wire");
            status.set(401);
            boolean rejected = false;
            try {
                kotlinx.coroutines.BuildersKt.runBlocking(kotlin.coroutines.EmptyCoroutineContext.INSTANCE,
                    (scope, continuation) -> api.recognize("Bearer invalid-test", requestObject, continuation));
            } catch (retrofit2.HttpException expected) {
                rejected = expected.code() == 401;
            }
            require(rejected, "HTTP failure is not interpreted as recognition success");
        } finally {
            server.stop(0);
            client.dispatcher().executorService().shutdownNow();
            client.connectionPool().evictAll();
        }
        System.out.println("PASS: actual Retrofit HTTP request/response, URL, image body, authorization and 401");
        System.out.println("PASS: geometry JSON, evidence, uncertainty, invalid responses, three school stages, multimodal request and response");
    }
    static void reject(String value, String label) {
        try { GeometryProtocol.INSTANCE.parse(value); }
        catch (Exception expected) { return; }
        throw new AssertionError(label);
    }
    static void rejectEndpoint(String url, String model, boolean allowHttp) {
        try { VisionEndpoint.INSTANCE.validate(url, model, allowHttp); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("invalid endpoint accepted");
    }
    static void require(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
}
