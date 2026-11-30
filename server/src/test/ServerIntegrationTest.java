package server;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Map;

/** Small dependency-free API smoke test used by CI. */
public final class ServerIntegrationTest {
    public static void main(String[] args) throws Exception {
        FakeControl control = new FakeControl(2);
        HttpServer server = new HttpServer(0, new CameraService(2, control));
        Thread serverThread = new Thread(server::start, "test-camera-server");
        serverThread.start();
        if (!server.awaitReady(5000)) throw new AssertionError("Server did not become ready");

        try {
            HttpClient client = HttpClient.newHttpClient();
            String base = "http://localhost:" + server.getBoundPort();
            assertStatus(client, request(base + "/api/cameras", "GET", null), 200);
            assertStatus(client, request(base + "/api/cameras/999", "GET", null), 404);
            assertStatus(client, request(base + "/api/cameras/0/record", "POST", "{\"action\":123}"), 400);
            assertStatus(client, request(base + "/api/cameras/0/record", "POST", "{\"action\":\"INVALID\"}"), 400);
            assertStatus(client, request(base + "/api/cameras/0/record", "POST", "{\"action\":\"START\"}"), 200);
            if (!"RECORDING".equals(control.status(0))) throw new AssertionError("START was not applied");
            assertStatus(client, request(base + "/api/cameras/all/record", "POST", "{\"action\":\"STOP\"}"), 200);
            if (!"STOPPED".equals(control.status(0)) || !"STOPPED".equals(control.status(1))) throw new AssertionError("STOP ALL was not applied");
        } finally {
            server.stop();
            serverThread.join(5000);
        }
    }

    private static HttpResponse<String> request(String url, String method, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url));
        if (body == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.method(method, HttpRequest.BodyPublishers.ofString(body)).header("Content-Type", "application/json");
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertStatus(HttpClient ignored, HttpResponse<String> response, int expected) {
        if (response.statusCode() != expected) throw new AssertionError("Expected HTTP " + expected + ", got " + response.statusCode() + ": " + response.body());
    }

    private static final class FakeControl implements CameraControl {
        private final Map<Integer, String> states = new HashMap<>();
        FakeControl(int count) { for (int i = 0; i < count; i++) states.put(i, "STOPPED"); }
        public String status(int id) { return states.get(id); }
        public void start(int id) { states.put(id, "RECORDING"); }
        public void stop(int id) { states.put(id, "STOPPED"); }
    }
}
