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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LayerNewTest {
    private final PrintStream out = System.out;
    private final PrintStream err = System.err;
    private final InputStream in = System.in;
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
            var body = "{\"layerId\": 2}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, body.length);
            exchange.getResponseBody().write(body);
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
        System.setIn(in);
        server.stop(0);
    }

    @Test
    void new_sends_the_request_after_confirmation() {
        System.setIn(new ByteArrayInputStream("y\n".getBytes(StandardCharsets.UTF_8)));

        assertThat(new CommandLine(new LayerNew(context)).execute()).isZero();

        assertThat(request).isEqualTo("POST /layers");
        assertThat(errors.toString()).contains("padded").contains("[y/N]");
    }

    @Test
    void new_does_nothing_if_not_confirmed() {
        System.setIn(new ByteArrayInputStream("\n".getBytes(StandardCharsets.UTF_8)));

        assertThat(new CommandLine(new LayerNew(context)).execute()).isEqualTo(1);

        assertThat(request).isNull();
        assertThat(errors.toString()).contains("Not confirmed; nothing done.");
    }

    @Test
    void new_does_nothing_if_input_is_closed() {
        System.setIn(new ByteArrayInputStream(new byte[0]));

        assertThat(new CommandLine(new LayerNew(context)).execute()).isEqualTo(1);

        assertThat(request).isNull();
    }

    @Test
    void new_with_yes_does_not_ask() {
        assertThat(new CommandLine(new LayerNew(context)).execute("--yes")).isZero();

        assertThat(request).isEqualTo("POST /layers");
        assertThat(errors.toString()).doesNotContain("[y/N]");
    }
}
