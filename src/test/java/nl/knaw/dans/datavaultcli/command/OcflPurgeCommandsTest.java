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
import nl.knaw.dans.datavaultcli.Context;
import nl.knaw.dans.datavaultcli.api.PurgeJobDto;
import nl.knaw.dans.datavaultcli.api.PurgeRequestDto;
import nl.knaw.dans.datavaultcli.client.ApiException;
import nl.knaw.dans.datavaultcli.client.OcflApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OcflPurgeCommandsTest {
    private static final String OBJECT_ID = "urn:nbn:nl:ui:13-abc";

    private final Context context = mock(Context.class);
    private final OcflApi api = mock(OcflApi.class);
    private final PrintStream out = System.out;
    private final PrintStream err = System.err;
    private final InputStream in = System.in;
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errors = new ByteArrayOutputStream();

    @BeforeEach
    void set_up() {
        when(context.getOcflApi()).thenReturn(api);
        System.setOut(new PrintStream(output));
        System.setErr(new PrintStream(errors));
    }

    @AfterEach
    void tear_down() {
        System.setOut(out);
        System.setErr(err);
        System.setIn(in);
    }

    @Test
    void purge_object_with_yes_starts_the_job_and_prints_it() throws Exception {
        var job = job();
        when(api.ocflObjectsIdPurgePost(OBJECT_ID, new PurgeRequestDto().reason("ticket DD-1"))).thenReturn(job);

        var exitCode = new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--reason", "ticket DD-1", "--yes");

        assertThat(exitCode).isZero();
        assertThat(new ObjectMapper().readTree(output.toString()).get("id").asText()).isEqualTo(job.getId().toString());
        assertThat(errors.toString()).contains("Purge job " + job.getId() + " started").contains("ocfl purge-status " + OBJECT_ID)
            .contains("rearchive");
    }

    @Test
    void purge_object_asks_for_confirmation_by_typing_the_object_id() throws Exception {
        when(api.ocflObjectsIdPurgePost(anyString(), any())).thenReturn(job());
        System.setIn(new ByteArrayInputStream((OBJECT_ID + "\n").getBytes(StandardCharsets.UTF_8)));

        var exitCode = new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--reason", "r");

        assertThat(exitCode).isZero();
        assertThat(errors.toString()).contains("Type the object ID to confirm");
        verify(api).ocflObjectsIdPurgePost(OBJECT_ID, new PurgeRequestDto().reason("r"));
    }

    @Test
    void purge_object_does_nothing_if_not_confirmed() throws Exception {
        System.setIn(new ByteArrayInputStream("other\n".getBytes(StandardCharsets.UTF_8)));

        var exitCode = new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--reason", "r");

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("Not confirmed");
        verify(api, never()).ocflObjectsIdPurgePost(anyString(), any());
    }

    @Test
    void purge_object_requires_a_non_blank_reason() throws Exception {
        assertThat(new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--yes")).isNotZero();
        assertThat(new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--yes", "--reason", " ")).isEqualTo(1);
        verify(api, never()).ocflObjectsIdPurgePost(anyString(), any());
    }

    @Test
    void purge_object_prints_the_message_of_a_conflict() throws Exception {
        var body = "{\"message\":\"Object " + OBJECT_ID + " is not blocked; block it first\"}";
        when(api.ocflObjectsIdPurgePost(anyString(), any())).thenThrow(new ApiException(409, "Conflict", Map.of(), body));

        var exitCode = new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--reason", "r", "--yes");

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("Error: Object " + OBJECT_ID + " is not blocked; block it first");
    }

    @Test
    void purge_object_with_wait_polls_until_finished_and_exits_with_the_result() throws Exception {
        var job = job();
        var running = job().id(job.getId()).started(OffsetDateTime.now());
        var finished = job().id(job.getId()).finished(OffsetDateTime.now()).result(PurgeJobDto.ResultEnum.SUCCESS).layersToRearchive(List.of(1L))
            .emptyLayers(List.of(2L));
        when(api.ocflObjectsIdPurgePost(anyString(), any())).thenReturn(job);
        when(api.ocflPurgeJobsJobIdGet(job.getId())).thenReturn(running, finished);

        var exitCode = new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--reason", "r", "--yes", "--wait", "--poll-interval-ms",
            "1");

        assertThat(exitCode).isZero();
        assertThat(new ObjectMapper().readTree(output.toString()).get("result").asText()).isEqualTo("SUCCESS");
        assertThat(errors.toString()).contains("Layers to close and rearchive: [1]. Empty layers: [2].");
    }

    @Test
    void purge_object_with_wait_exits_with_1_if_the_job_failed() throws Exception {
        var job = job();
        when(api.ocflObjectsIdPurgePost(anyString(), any())).thenReturn(job);
        when(api.ocflPurgeJobsJobIdGet(job.getId()))
            .thenReturn(job().id(job.getId()).finished(OffsetDateTime.now()).result(PurgeJobDto.ResultEnum.FAILED).message("not blocked"));

        var exitCode = new CommandLine(new OcflPurgeObject(context)).execute(OBJECT_ID, "--reason", "r", "--yes", "--wait", "--poll-interval-ms",
            "1");

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("failed: not blocked");
    }

    @Test
    void purge_status_prints_the_latest_job_or_all_jobs() throws Exception {
        var latest = job().finished(OffsetDateTime.now()).result(PurgeJobDto.ResultEnum.SUCCESS).layersToRearchive(List.of(1L));
        var older = job().finished(OffsetDateTime.now()).result(PurgeJobDto.ResultEnum.FAILED);
        when(api.ocflObjectsIdPurgeJobsGet(OBJECT_ID)).thenReturn(List.of(latest, older));

        assertThat(new CommandLine(new OcflPurgeStatus(context)).execute(OBJECT_ID)).isZero();
        assertThat(new ObjectMapper().readTree(output.toString()).get("id").asText()).isEqualTo(latest.getId().toString());
        assertThat(errors.toString()).contains("succeeded").contains("Layers to close and rearchive: [1]")
            .contains("Empty layers: none");

        output.reset();
        assertThat(new CommandLine(new OcflPurgeStatus(context)).execute(OBJECT_ID, "--all")).isZero();
        assertThat(new ObjectMapper().readTree(output.toString()).size()).isEqualTo(2);
    }

    @Test
    void purge_status_fails_if_there_are_no_jobs() throws Exception {
        when(api.ocflObjectsIdPurgeJobsGet(OBJECT_ID)).thenReturn(List.of());

        assertThat(new CommandLine(new OcflPurgeStatus(context)).execute(OBJECT_ID)).isEqualTo(1);
        assertThat(errors.toString()).contains("No purge jobs for object " + OBJECT_ID);
    }

    private static PurgeJobDto job() {
        return new PurgeJobDto().id(UUID.randomUUID()).objectId(OBJECT_ID).reason("r").created(OffsetDateTime.now());
    }
}
