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
import nl.knaw.dans.datavaultcli.api.ExportJobDto;
import nl.knaw.dans.datavaultcli.api.ExportJobLayerDto;
import nl.knaw.dans.datavaultcli.api.ExportRequestDto;
import nl.knaw.dans.datavaultcli.client.ApiException;
import nl.knaw.dans.datavaultcli.client.OcflApi;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OcflExportCommandsTest {
    private static final String OBJECT_1 = "urn:nbn:nl:ui:13-abc";
    private static final String OBJECT_2 = "urn:nbn:nl:ui:13-def";
    private static final UUID JOB_ID = UUID.fromString("0b6f5b8e-2f6e-4a52-9a33-6d8f2f1c7a10");

    private final Path testDir = Path.of("target/test/OcflExportCommandsTest");
    private final Context context = mock(Context.class);
    private final OcflApi api = mock(OcflApi.class);
    private final PrintStream out = System.out;
    private final PrintStream err = System.err;
    private final InputStream in = System.in;
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errors = new ByteArrayOutputStream();

    @BeforeEach
    void set_up() throws Exception {
        FileUtils.deleteDirectory(testDir.toFile());
        Files.createDirectories(testDir);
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

    private static ExportJobDto job() {
        return new ExportJobDto()
            .id(JOB_ID)
            .state(ExportJobDto.StateEnum.PENDING)
            .allObjects(false)
            .objectCount(2L)
            .upToLayerId(1000L)
            .stateAt(OffsetDateTime.parse("2026-12-01T10:00:00Z"))
            .storageRoot("/data/export/" + JOB_ID + "/root")
            .directoryExists(true)
            .created(OffsetDateTime.parse("2026-12-07T09:00:00Z"));
    }

    /*
     * The export command with its subcommands, as the CLI wires them.
     */
    private CommandLine exportCommand() {
        return new CommandLine(new OcflExport(context))
            .addSubcommand(new OcflExportList(context))
            .addSubcommand(new OcflExportStatus(context))
            .addSubcommand(new OcflExportCancel(context))
            .addSubcommand(new OcflExportDelete(context));
    }

    @Test
    void export_with_object_ids_creates_a_job_and_prints_it() throws Exception {
        when(api.ocflExportJobsPost(any())).thenReturn(job().objectsChangedLater(List.of(OBJECT_2)));

        var exitCode = exportCommand().execute(OBJECT_1, OBJECT_2);

        assertThat(exitCode).isZero();
        verify(api).ocflExportJobsPost(new ExportRequestDto().objectIds(List.of(OBJECT_1, OBJECT_2)));
        assertThat(new ObjectMapper().readTree(output.toString()).get("id").asText()).isEqualTo(JOB_ID.toString());
        assertThat(errors.toString())
            .contains("Export job " + JOB_ID + " created for 2 objects, as they were up to and including layer 1000")
            .contains("Storage root: /data/export/" + JOB_ID + "/root")
            .contains("1 of the objects have changes in newer layers, which are not exported: " + OBJECT_2)
            .contains("ocfl export status " + JOB_ID);
    }

    @Test
    void export_all_passes_the_layer() throws Exception {
        when(api.ocflExportJobsPost(any())).thenReturn(job().allObjects(true).objectCount(null));

        var exitCode = exportCommand().execute("--all", "--up-to-layer", "1000");

        assertThat(exitCode).isZero();
        verify(api).ocflExportJobsPost(new ExportRequestDto().all(true).upToLayerId(1000L));
        assertThat(errors.toString()).contains("created for all objects");
    }

    @Test
    void export_from_file_reads_the_ids_skipping_blank_lines_and_duplicates() throws Exception {
        var file = Files.writeString(testDir.resolve("ids.txt"), OBJECT_1 + "\n\n  " + OBJECT_2 + "  \n" + OBJECT_1 + "\n");
        when(api.ocflExportJobsPost(any())).thenReturn(job());

        var exitCode = exportCommand().execute("--from-file", file.toString());

        assertThat(exitCode).isZero();
        verify(api).ocflExportJobsPost(new ExportRequestDto().objectIds(List.of(OBJECT_1, OBJECT_2)));
    }

    @Test
    void export_from_standard_input() throws Exception {
        System.setIn(new ByteArrayInputStream((OBJECT_1 + "\n").getBytes(StandardCharsets.UTF_8)));
        when(api.ocflExportJobsPost(any())).thenReturn(job());

        var exitCode = exportCommand().execute("--from-file", "-");

        assertThat(exitCode).isZero();
        verify(api).ocflExportJobsPost(new ExportRequestDto().objectIds(List.of(OBJECT_1)));
    }

    @Test
    void export_refuses_an_empty_file() throws Exception {
        var file = Files.writeString(testDir.resolve("empty.txt"), "\n");

        var exitCode = exportCommand().execute("--from-file", file.toString());

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("No object IDs in " + file);
        verify(api, never()).ocflExportJobsPost(any());
    }

    @Test
    void export_requires_exactly_one_of_ids_from_file_and_all() throws Exception {
        assertThat(exportCommand().execute()).isEqualTo(2);
        assertThat(exportCommand().execute("--all", OBJECT_1)).isEqualTo(2);
        assertThat(exportCommand().execute("--all", "--from-file", "ids.txt")).isEqualTo(2);
        assertThat(errors.toString()).contains("Give either object IDs, --from-file or --all");
        verify(api, never()).ocflExportJobsPost(any());
    }

    @Test
    void export_prints_the_objects_of_a_bad_request() throws Exception {
        var body = "{\"message\":\"Some objects do not exist, or have no files up to and including layer 1000\",\"unknownObjects\":[\"" + OBJECT_1
            + "\"],\"objectsWithoutFiles\":[\"" + OBJECT_2 + "\"]}";
        when(api.ocflExportJobsPost(any())).thenThrow(new ApiException(400, "Bad Request", Map.of(), body));

        var exitCode = exportCommand().execute(OBJECT_1, OBJECT_2);

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString())
            .contains("Error: Some objects do not exist, or have no files up to and including layer 1000")
            .contains("Objects that do not exist: " + OBJECT_1)
            .contains("Objects without files up to the layer (created later): " + OBJECT_2);
    }

    @Test
    void export_prints_the_layers_of_a_conflict() throws Exception {
        var body = "{\"message\":\"Layers up to and including layer 1000 are not ARCHIVED\",\"layersNotArchived\":[900,1000]}";
        when(api.ocflExportJobsPost(any())).thenThrow(new ApiException(409, "Conflict", Map.of(), body));

        var exitCode = exportCommand().execute("--all");

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("Error: Layers up to and including layer 1000 are not ARCHIVED")
            .contains("Layers that are not ARCHIVED: 900, 1000");
    }

    @Test
    void export_prints_why_exporting_is_disabled() throws Exception {
        var body = "Exporting is disabled in the configuration of the service (dataVault.export.enabled)";
        when(api.ocflExportJobsPost(any())).thenThrow(new ApiException(403, "Forbidden", Map.of(), body));

        var exitCode = exportCommand().execute("--all");

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("HTTP 403: " + body);
    }

    @Test
    void list_is_a_subcommand_and_prints_a_short_entry_per_job() throws Exception {
        when(api.ocflExportJobsGet()).thenReturn(List.of(job().warnings(List.of("a warning"))));

        var exitCode = exportCommand().execute("list");

        assertThat(exitCode).isZero();
        verify(api, never()).ocflExportJobsPost(any());
        var jobs = new ObjectMapper().readTree(output.toString());
        assertThat(jobs).hasSize(1);
        assertThat(jobs.get(0).get("id").asText()).isEqualTo(JOB_ID.toString());
        assertThat(jobs.get(0).get("state").asText()).isEqualTo("PENDING");
        assertThat(jobs.get(0).get("objects").asLong()).isEqualTo(2L);
        assertThat(jobs.get(0).get("directoryExists").asBoolean()).isTrue();
        assertThat(jobs.get(0).has("warnings")).isFalse();
    }

    @Test
    void list_full_prints_the_jobs_as_returned() throws Exception {
        when(api.ocflExportJobsGet()).thenReturn(List.of(job().warnings(List.of("a warning"))));

        var exitCode = exportCommand().execute("list", "--full");

        assertThat(exitCode).isZero();
        assertThat(new ObjectMapper().readTree(output.toString()).get(0).get("warnings").get(0).asText()).isEqualTo("a warning");
    }

    @Test
    void status_prints_the_job_and_a_summary() throws Exception {
        var job = job().state(ExportJobDto.StateEnum.RUNNING).phase(ExportJobDto.PhaseEnum.FETCHING).fileCount(1234L).layerCount(3).layersDone(1)
            .layers(List.of(new ExportJobLayerDto().layerId(900L).fileCount(1000L).state(ExportJobLayerDto.StateEnum.DOWNLOADING)));
        when(api.ocflExportJobsJobIdGet(JOB_ID)).thenReturn(job);

        var exitCode = exportCommand().execute("status", JOB_ID.toString());

        assertThat(exitCode).isZero();
        assertThat(new ObjectMapper().readTree(output.toString()).get("layers").get(0).get("state").asText()).isEqualTo("DOWNLOADING");
        assertThat(errors.toString())
            .contains("Export job " + JOB_ID + " (2 objects, up to layer 1000) is RUNNING (FETCHING); 1 of 3 layers done, 1234 files.");
    }

    @Test
    void status_mentions_warnings_the_message_and_a_missing_directory() throws Exception {
        var job = job().state(ExportJobDto.StateEnum.DONE).fileCount(10L).layerCount(1).layersDone(1).warnings(List.of("w1", "w2"))
            .message("Exported 10 files of 2 objects; 2 warnings.").directoryExists(false);
        when(api.ocflExportJobsJobIdGet(JOB_ID)).thenReturn(job);

        exportCommand().execute("status", JOB_ID.toString());

        assertThat(errors.toString()).contains("is DONE; 1 of 1 layers done, 10 files; 2 warnings. Exported 10 files of 2 objects; 2 warnings. "
            + "The directory of the job no longer exists.");
    }

    @Test
    void status_of_an_unknown_job() throws Exception {
        when(api.ocflExportJobsJobIdGet(JOB_ID)).thenThrow(new ApiException(404, "Not Found"));

        var exitCode = exportCommand().execute("status", JOB_ID.toString());

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("Export job not found: " + JOB_ID);
    }

    @Test
    void status_refuses_a_job_id_that_is_not_a_uuid() {
        assertThat(exportCommand().execute("status", "not-a-uuid")).isEqualTo(2);
    }

    @Test
    void cancel_prints_the_job() throws Exception {
        when(api.ocflExportJobsJobIdCancelPost(JOB_ID)).thenReturn(job().state(ExportJobDto.StateEnum.CANCELLING));

        var exitCode = exportCommand().execute("cancel", JOB_ID.toString());

        assertThat(exitCode).isZero();
        assertThat(new ObjectMapper().readTree(output.toString()).get("state").asText()).isEqualTo("CANCELLING");
        assertThat(errors.toString()).contains("is being cancelled");
    }

    @Test
    void cancel_of_a_finished_job_suggests_deleting_it() throws Exception {
        when(api.ocflExportJobsJobIdCancelPost(JOB_ID)).thenThrow(new ApiException(409, "Conflict"));

        var exitCode = exportCommand().execute("cancel", JOB_ID.toString());

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("has already finished").contains("ocfl export delete " + JOB_ID);
    }

    @Test
    void delete_deletes_the_job() throws Exception {
        var exitCode = exportCommand().execute("delete", JOB_ID.toString());

        assertThat(exitCode).isZero();
        verify(api).ocflExportJobsJobIdDelete(JOB_ID);
        assertThat(errors.toString()).contains("Export job " + JOB_ID + " and its directory have been deleted.");
        assertThat(output.toString()).isEmpty();
    }

    @Test
    void delete_of_an_unfinished_job_suggests_cancelling_it() throws Exception {
        doThrow(new ApiException(409, "Conflict")).when(api).ocflExportJobsJobIdDelete(JOB_ID);

        var exitCode = exportCommand().execute("delete", JOB_ID.toString());

        assertThat(exitCode).isEqualTo(1);
        assertThat(errors.toString()).contains("has not finished").contains("ocfl export cancel " + JOB_ID);
    }
}
