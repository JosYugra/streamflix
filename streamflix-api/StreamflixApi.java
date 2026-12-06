import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** API local para que el navegador consulte TMDB sin recibir la API Key. */
public class StreamflixApi {
    private static final int PORT = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
    private static final String TMDB_BASE = "https://api.themoviedb.org/3";
    private static final String API_KEY = System.getenv("TMDB_API_KEY");
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    public static void main(String[] args) throws IOException {
        if (API_KEY == null || API_KEY.isBlank()) {
            System.err.println("Falta la variable de entorno TMDB_API_KEY.");
            System.err.println("Configúrala antes de iniciar la API.");
            System.exit(1);
        }

        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", PORT), 0);
        server.createContext("/api/peliculas/tendencia", exchange -> {
            String page = queryParams(exchange.getRequestURI().getRawQuery()).getOrDefault("page", "1");
            if (!page.matches("[1-3]")) page = "1";
            proxy(exchange, "/trending/movie/week", Map.of("page", page));
        });
        server.createContext("/api/peliculas/genero", exchange -> {
            Map<String, String> params = queryParams(exchange.getRequestURI().getRawQuery());
            String genre = params.getOrDefault("genre", "");
            String page = params.getOrDefault("page", "1");
            if (!genre.matches("\\d+") || !page.matches("[1-2]")) {
                send(exchange, 400, "{\"error\":\"El género o la página no son válidos.\"}");
                return;
            }
            proxy(exchange, "/discover/movie", Map.of(
                    "with_genres", genre,
                    "sort_by", "popularity.desc",
                    "vote_count.gte", "20",
                    "page", page
            ));
        });
        server.createContext("/api/peliculas/buscar", exchange -> {
            String query = queryParams(exchange.getRequestURI().getRawQuery()).getOrDefault("q", "");
            if (query.isBlank()) {
                send(exchange, 400, "{\"error\":\"Debes enviar el parámetro q.\"}");
                return;
            }
            proxy(exchange, "/search/movie", Map.of("query", query));
        });
        server.createContext("/api/peliculas/detalle", exchange -> {
            String id = queryParams(exchange.getRequestURI().getRawQuery()).getOrDefault("id", "");
            if (!id.matches("\\d+")) {
                send(exchange, 400, "{\"error\":\"El id de película no es válido.\"}");
                return;
            }
            proxy(exchange, "/movie/" + id, Map.of());
        });
        server.createContext("/api/peliculas/trailer", exchange -> trailer(exchange));
        server.createContext("/api/peliculas/recomendadas", exchange -> related(exchange));

        server.start();
        System.out.println("StreamFlix API activa en http://localhost:" + PORT);
        System.out.println("La API Key se mantiene únicamente en el proceso Java.");
    }

    private static void proxy(HttpExchange exchange, String path, Map<String, String> extraParams) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, "{\"error\":\"Método no permitido.\"}");
            return;
        }

        StringBuilder url = new StringBuilder(TMDB_BASE).append(path)
                .append("?api_key=").append(encode(API_KEY))
                .append("&language=es-ES&include_adult=false");
        extraParams.forEach((key, value) -> url.append('&').append(key).append('=').append(encode(value)));

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url.toString()))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            send(exchange, response.statusCode(), response.body());
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            send(exchange, 502, "{\"error\":\"La consulta a TMDB fue interrumpida.\"}");
        } catch (Exception error) {
            send(exchange, 502, "{\"error\":\"No se pudo consultar TMDB.\"}");
        }
    }

    private static void trailer(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, "{\"error\":\"Método no permitido.\"}");
            return;
        }
        String id = queryParams(exchange.getRequestURI().getRawQuery()).getOrDefault("id", "");
        if (!id.matches("\\d+")) {
            send(exchange, 400, "{\"error\":\"El id de película no es válido.\"}");
            return;
        }

        String path = "/movie/" + id + "/videos";
        String body = fetchTmdb(path, "es-ES");
        if (body.isBlank() || body.matches("(?s).*\\\"results\\\"\\s*:\\s*\\[\\s*\\].*")) body = fetchTmdb(path, "en-US");
        if (body.isBlank() || body.matches("(?s).*\\\"results\\\"\\s*:\\s*\\[\\s*\\].*")) body = fetchTmdb(path, null);
        send(exchange, 200, body.isBlank() ? "{\"results\":[]}" : body);
    }

    private static void related(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, "{\"error\":\"Método no permitido.\"}");
            return;
        }
        String id = queryParams(exchange.getRequestURI().getRawQuery()).getOrDefault("id", "");
        if (!id.matches("\\d+")) {
            send(exchange, 400, "{\"error\":\"El id de película no es válido.\"}");
            return;
        }
        String body = fetchTmdb("/movie/" + id + "/recommendations", "es-ES");
        if (body.isBlank()) body = fetchTmdb("/movie/" + id + "/recommendations", "en-US");
        send(exchange, 200, body.isBlank() ? "{\"results\":[]}" : body);
    }

    private static String fetchTmdb(String path, String language) {
        try {
            StringBuilder url = new StringBuilder(TMDB_BASE).append(path)
                    .append("?api_key=").append(encode(API_KEY));
            if (language != null) url.append("&language=").append(encode(language));
            HttpRequest request = HttpRequest.newBuilder(URI.create(url.toString()))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() == 200 ? response.body() : "";
        } catch (Exception error) {
            return "";
        }
    }

    private static Map<String, String> queryParams(String rawQuery) {
        Map<String, String> params = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return params;
        for (String item : rawQuery.split("&")) {
            String[] pair = item.split("=", 2);
            if (pair.length == 2) {
                params.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8), URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
            }
        }
        return params;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
