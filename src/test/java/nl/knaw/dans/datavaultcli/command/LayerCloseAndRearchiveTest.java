/*
 * Copyright (C) 2022 DANS - Data Archiving and Networked Services (info@dans.knaw.nl)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package nl.knaw.dans.datavaultcli.command;

import com.sun.net.httpserver.HttpServer;
import nl.knaw.dans.datavaultcli.Context;
import nl.knaw.dans.datavaultcli.client.ApiClient;
import nl.knaw.dans.datavaultcli.client.DefaultApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LayerCloseAndRearchiveTest {
    private final PrintStream out = System.out;
    private final PrintStream err = System.err;
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errors = new ByteArrayOutputStream();
    private HttpServer server;
    private Context context;
    private String request;

    @BeforeEach
    void set_up() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/layers", exchange -> {
            request = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            switch (exchange.getRequestURI().getPath()) {
                case "/layers/1/close" -> exchange.sendResponseHeaders(200, -1);
                case "/layers/1/rearchive", "/layers/1/archive" -> exchange.sendResponseHeaders(202, -1);
                case "/layers/3/close", "/layers/3/archive", "/layers/3/rearchive" -> {
                    var body = "Layer 3 is the top layer".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(400, body.length);
                    exchange.getResponseBody().write(body);
                }
                default -> {
                    var body = "refused by the service".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(409, body.length);
                    exchange.getResponseBody().write(body);
                }
            }
            exchange.close();
        });
        server.start();
        var client = new ApiClient();
        client.setBasePath("http://127.0.0.1:" + server.getAddress().getPort());
        var api = new DefaultApi();
        api.setApiClient(client);
        context = mock(Context.class);
        when(context.getApi()).thenReturn(api);
        System.setOut(new PrintStream(output));
        System.setErr(new PrintStream(errors));
    }

    @AfterEach
    void tear_down() {
        System.setOut(out);
        System.setErr(err);
        server.stop(0);
    }

    @Test
    void close_posts_the_request_and_confirms_on_stderr() {
        assertThat(new CommandLine(new LayerClose(context)).execute("1")).isZero();

        assertThat(request).isEqualTo("POST /layers/1/close");
        assertThat(errors.toString()).contains("Closed layer with id: 1");
        assertThat(output.toString()).isEmpty();
    }

    @Test
    void rearchive_posts_the_request_and_confirms_on_stderr() {
        assertThat(new CommandLine(new LayerRearchive(context)).execute("1")).isZero();

        assertThat(request).isEqualTo("POST /layers/1/rearchive");
        assertThat(errors.toString()).contains("Rearchive request accepted for layer id: 1");
        assertThat(output.toString()).isEmpty();
    }

    @Test
    void errors_are_reported_on_stderr() {
        assertThat(new CommandLine(new LayerClose(context)).execute("2")).isEqualTo(1);
        assertThat(new CommandLine(new LayerRearchive(context)).execute("2")).isEqualTo(1);

        assertThat(errors.toString()).contains("Error: HTTP 409: refused by the service");
        assertThat(output.toString()).isEmpty();
    }

    @Test
    void archive_posts_the_request_and_confirms_on_stderr() {
        assertThat(new CommandLine(new LayerArchive(context)).execute("1")).isZero();

        assertThat(request).isEqualTo("POST /layers/1/archive");
        assertThat(errors.toString()).contains("Archive request accepted for layer id: 1");
        assertThat(output.toString()).isEmpty();
    }

    @Test
    void refusals_for_the_top_layer_show_the_reason_given_by_the_service() {
        assertThat(new CommandLine(new LayerClose(context)).execute("3")).isEqualTo(1);
        assertThat(new CommandLine(new LayerArchive(context)).execute("3")).isEqualTo(1);
        assertThat(new CommandLine(new LayerRearchive(context)).execute("3")).isEqualTo(1);

        assertThat(errors.toString().lines()).containsExactly(
            "Error: HTTP 400: Layer 3 is the top layer",
            "Error: HTTP 400: Layer 3 is the top layer",
            "Error: HTTP 400: Layer 3 is the top layer");
        assertThat(output.toString()).isEmpty();
    }
}
