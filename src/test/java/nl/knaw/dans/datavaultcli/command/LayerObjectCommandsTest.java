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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import nl.knaw.dans.datavaultcli.Context;
import nl.knaw.dans.datavaultcli.api.LayerJobDto;
import nl.knaw.dans.datavaultcli.api.LayerStatusDto;
import nl.knaw.dans.datavaultcli.api.LayerStatusDto.StatusEnum;
import nl.knaw.dans.datavaultcli.api.OcflObjectDetailsDto;
import nl.knaw.dans.datavaultcli.client.ApiClient;
import nl.knaw.dans.datavaultcli.client.ApiException;
import nl.knaw.dans.datavaultcli.client.DefaultApi;
import nl.knaw.dans.datavaultcli.client.OcflApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LayerObjectCommandsTest {
    private static final String OBJECT_ID = "urn:nbn:o1";
    private static final String ROOT_PATH = "000/000/0o1/o1";
    private final Context context = mock(Context.class);
    private final DefaultApi api = mock(DefaultApi.class);
    private final OcflApi ocflApi = mock(OcflApi.class);
    private final PrintStream out = System.out;
    private final PrintStream err = System.err;
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errors = new ByteArrayOutputStream();

    @BeforeEach
    void set_up() throws Exception {
        when(context.getApi()).thenReturn(api);
        when(context.getOcflApi()).thenReturn(ocflApi);
        when(ocflApi.ocflObjectsIdDetailsGet(OBJECT_ID)).thenReturn(new OcflObjectDetailsDto().id(OBJECT_ID).rootPath(ROOT_PATH));
        System.setOut(new PrintStream(output));
        System.setErr(new PrintStream(errors));
    }

    @AfterEach
    void tear_down() {
        System.setOut(out);
        System.setErr(err);
    }

    private static LayerStatusDto layer(long id, StatusEnum status) {
        return new LayerStatusDto().layerId(id).status(status).sizeInBytes(status == StatusEnum.ARCHIVED ? null : 10L);
    }

    private static LayerJobDto reopenJob(long layerId) {
        return new LayerJobDto().id(UUID.randomUUID()).layerId(layerId).type(LayerJobDto.TypeEnum.REOPEN).status(LayerJobDto.StatusEnum.PENDING);
    }

    // list-ids

    @Test
    void list_ids_without_options_lists_all_layers() throws Exception {
        when(api.layersIdsGet(null, null)).thenReturn(List.of(1L, 2L));

        assertThat(new CommandLine(new LayerGetIds(context)).execute()).isZero();

        assertThat(new ObjectMapper().readTree(output.toString()).toString()).isEqualTo("[1,2]");
        verifyNoInteractions(ocflApi);
    }

    @Test
    void list_ids_passes_the_state_options_to_the_service() throws Exception {
        when(api.layersIdsGet(List.of("OPEN", "ARCHIVED"), null)).thenReturn(List.of(1L, 3L));

        assertThat(new CommandLine(new LayerGetIds(context)).execute("--archived", "--open")).isZero();

        assertThat(new ObjectMapper().readTree(output.toString()).toString()).isEqualTo("[1,3]");
    }

    @Test
    void list_ids_for_object_passes_the_root_path_of_the_object() throws Exception {
        when(api.layersIdsGet(List.of("CLOSED"), ROOT_PATH)).thenReturn(List.of(2L));

        assertThat(new CommandLine(new LayerGetIds(context)).execute("--for-object", OBJECT_ID, "--closed")).isZero();

        assertThat(new ObjectMapper().readTree(output.toString()).toString()).isEqualTo("[2]");
    }

    @Test
    void list_ids_for_an_unknown_object_fails() throws Exception {
        when(ocflApi.ocflObjectsIdDetailsGet("missing")).thenThrow(new ApiException(404, "Not Found"));

        assertThat(new CommandLine(new LayerGetIds(context)).execute("--for-object", "missing")).isEqualTo(1);

        assertThat(errors.toString()).contains("Object not found: missing");
        assertThat(output.toString()).isEmpty();
        verifyNoInteractions(api);
    }

    @Test
    void list_ids_fails_if_the_service_does_not_report_the_root_path() throws Exception {
        when(ocflApi.ocflObjectsIdDetailsGet(OBJECT_ID)).thenReturn(new OcflObjectDetailsDto().id(OBJECT_ID));

        assertThat(new CommandLine(new LayerGetIds(context)).execute("--for-object", OBJECT_ID)).isEqualTo(1);

        assertThat(errors.toString()).contains("did not report the root path");
        verifyNoInteractions(api);
    }

    @Test
    void list_ids_sends_repeated_state_and_encoded_path_query_parameters() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var query = new String[1];
        server.createContext("/layers/ids", exchange -> {
            query[0] = exchange.getRequestURI().getRawQuery();
            var bytes = "[2]".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            var client = new ApiClient();
            client.setBasePath("http://127.0.0.1:" + server.getAddress().getPort());
            var realApi = new DefaultApi();
            realApi.setApiClient(client);
            when(context.getApi()).thenReturn(realApi);

            assertThat(new CommandLine(new LayerGetIds(context)).execute("--open", "--closed", "--for-object", OBJECT_ID)).isZero();

            assertThat(query[0]).isEqualTo("state=OPEN&state=CLOSED&path=000%2F000%2F0o1%2Fo1");
            assertThat(new ObjectMapper().readTree(output.toString()).toString()).isEqualTo("[2]");
        }
        finally {
            server.stop(0);
        }
    }

    // top

    @Test
    void list_ids_with_top_lists_only_the_top_layer() throws Exception {
        when(api.layersIdsGet(null, null)).thenReturn(List.of(1L, 2L, 3L));
        when(api.layersTopGet()).thenReturn(layer(3L, StatusEnum.OPEN));

        assertThat(new CommandLine(new LayerGetIds(context)).execute("--top")).isZero();

        assertThat(new ObjectMapper().readTree(output.toString()).toString()).isEqualTo("[3]");
    }

    @Test
    void list_ids_with_exclude_top_lists_all_layers_but_the_top_layer() throws Exception {
        when(api.layersIdsGet(List.of("OPEN"), null)).thenReturn(List.of(1L, 3L));
        when(api.layersTopGet()).thenReturn(layer(3L, StatusEnum.OPEN));

        assertThat(new CommandLine(new LayerGetIds(context)).execute("--open", "--exclude-top")).isZero();

        assertThat(new ObjectMapper().readTree(output.toString()).toString()).isEqualTo("[1]");
    }

    @Test
    void list_ids_with_top_gives_an_empty_list_if_the_top_layer_does_not_match_the_other_options() throws Exception {
        when(api.layersIdsGet(List.of("ARCHIVED"), null)).thenReturn(List.of(1L, 2L));
        when(api.layersTopGet()).thenReturn(layer(3L, StatusEnum.OPEN));

        assertThat(new CommandLine(new LayerGetIds(context)).execute("--archived", "--top")).isZero();

        assertThat(new ObjectMapper().readTree(output.toString()).toString()).isEqualTo("[]");
    }

    @Test
    void list_ids_without_top_options_does_not_look_up_the_top_layer() throws Exception {
        when(api.layersIdsGet(null, null)).thenReturn(List.of(1L, 2L));

        assertThat(new CommandLine(new LayerGetIds(context)).execute()).isZero();

        verify(api, never()).layersTopGet();
    }

    @Test
    void list_ids_refuses_top_together_with_exclude_top() {
        assertThat(new CommandLine(new LayerGetIds(context)).execute("--top", "--exclude-top")).isNotZero();

        assertThat(errors.toString()).contains("mutually exclusive");
        assertThat(output.toString()).isEmpty();
        verifyNoInteractions(api);
    }

    @Test
    void top_prints_only_the_id_of_the_top_layer() throws Exception {
        when(api.layersTopGet()).thenReturn(layer(1764756000000L, StatusEnum.OPEN));

        assertThat(new CommandLine(new LayerTop(context)).execute()).isZero();

        assertThat(output.toString()).isEqualTo("1764756000000\n");
    }

    // reopen --for-object

    @Test
    void reopen_for_object_blocks_the_object_and_requests_reopening_of_the_layers_that_are_not_open() throws Exception {
        when(api.layersIdsGet(null, ROOT_PATH)).thenReturn(List.of(1L, 2L, 3L));
        when(api.layersIdGet(1L)).thenReturn(layer(1L, StatusEnum.ARCHIVED));
        when(api.layersIdGet(2L)).thenReturn(layer(2L, StatusEnum.CLOSED));
        when(api.layersIdGet(3L)).thenReturn(layer(3L, StatusEnum.OPEN));
        when(api.layersIdReopenPost(1L)).thenReturn(reopenJob(1L));
        when(api.layersIdReopenPost(2L)).thenReturn(reopenJob(2L));

        assertThat(new CommandLine(new LayerReopen(context)).execute("--for-object", OBJECT_ID)).isZero();

        var order = inOrder(ocflApi, api);
        order.verify(ocflApi).ocflObjectsIdBlockedPut(OBJECT_ID);
        order.verify(ocflApi).ocflObjectsIdDetailsGet(OBJECT_ID);
        order.verify(api).layersIdsGet(null, ROOT_PATH);
        verify(api, never()).layersIdReopenPost(3L);
        var json = new ObjectMapper().readTree(output.toString());
        assertThat(json.size()).isEqualTo(3);
        assertThat(json.get(0).get("status").asText()).isEqualTo("ARCHIVED");
        assertThat(json.get(0).get("latestJob").get("type").asText()).isEqualTo("REOPEN");
        assertThat(json.get(1).get("latestJob").get("layerId").asLong()).isEqualTo(2L);
        assertThat(json.get(2).get("status").asText()).isEqualTo("OPEN");
        assertThat(json.get(2).has("latestJob")).isFalse();
        assertThat(errors.toString())
            .contains("Object is blocked: " + OBJECT_ID)
            .contains("3 layer(s): 1 OPEN, 2 with a reopen job")
            .contains("Each reopened layer needs disk space on the server")
            .contains("Not all layers of the object are OPEN yet");
    }

    @Test
    void reopen_for_object_reports_when_all_layers_are_open() throws Exception {
        when(api.layersIdsGet(null, ROOT_PATH)).thenReturn(List.of(1L, 2L));
        when(api.layersIdGet(1L)).thenReturn(layer(1L, StatusEnum.OPEN));
        when(api.layersIdGet(2L)).thenReturn(layer(2L, StatusEnum.OPEN));

        assertThat(new CommandLine(new LayerReopen(context)).execute("--for-object", OBJECT_ID)).isZero();

        verify(api, never()).layersIdReopenPost(anyLong());
        assertThat(errors.toString())
            .contains("All layers of the object are OPEN: the object can be purged.")
            .doesNotContain("disk space");
    }

    @Test
    void reopen_for_object_with_leave_unblocked_does_not_block_the_object() throws Exception {
        when(api.layersIdsGet(null, ROOT_PATH)).thenReturn(List.of(1L));
        when(api.layersIdGet(1L)).thenReturn(layer(1L, StatusEnum.OPEN));

        assertThat(new CommandLine(new LayerReopen(context)).execute("--for-object", OBJECT_ID, "--leave-unblocked")).isZero();

        verify(ocflApi, never()).ocflObjectsIdBlockedPut(OBJECT_ID);
        assertThat(errors.toString()).doesNotContain("Object is blocked");
    }

    @Test
    void reopen_for_an_unknown_object_stops_before_reopening_anything() throws Exception {
        doThrow(new ApiException(404, "Not Found")).when(ocflApi).ocflObjectsIdBlockedPut("missing");

        assertThat(new CommandLine(new LayerReopen(context)).execute("--for-object", "missing")).isEqualTo(1);

        assertThat(errors.toString()).contains("Object not found: missing");
        assertThat(output.toString()).isEmpty();
        verifyNoInteractions(api);
    }

    @Test
    void reopen_for_object_continues_after_a_failed_reopen_request_and_exits_with_1() throws Exception {
        when(api.layersIdsGet(null, ROOT_PATH)).thenReturn(List.of(1L, 2L));
        when(api.layersIdGet(1L)).thenReturn(layer(1L, StatusEnum.CLOSED));
        when(api.layersIdGet(2L)).thenReturn(layer(2L, StatusEnum.ARCHIVED));
        when(api.layersIdReopenPost(1L)).thenThrow(new ApiException("Conflict", 409, null, "Layer 1 already has an unfinished ARCHIVE job"));
        when(api.layersIdReopenPost(2L)).thenReturn(reopenJob(2L));

        assertThat(new CommandLine(new LayerReopen(context)).execute("--for-object", OBJECT_ID)).isEqualTo(1);

        verify(api).layersIdReopenPost(2L);
        assertThat(new ObjectMapper().readTree(output.toString()).size()).isEqualTo(2);
        assertThat(errors.toString())
            .contains("reopening layer 1 failed: HTTP 409: Layer 1 already has an unfinished ARCHIVE job")
            .contains("0 OPEN, 1 with a reopen job, 1 for which reopening failed");
    }

    @Test
    void reopen_requires_either_an_id_or_for_object_but_not_both() {
        assertThat(new CommandLine(new LayerReopen(context)).execute()).isNotZero();
        assertThat(new CommandLine(new LayerReopen(context)).execute("1", "--for-object", OBJECT_ID)).isNotZero();
        assertThat(new CommandLine(new LayerReopen(context)).execute("1", "--leave-unblocked")).isNotZero();
        assertThat(errors.toString()).contains("--leave-unblocked can only be used with --for-object");
        verifyNoInteractions(api, ocflApi);
    }
}
