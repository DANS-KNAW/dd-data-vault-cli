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

import nl.knaw.dans.datavaultcli.Context;
import nl.knaw.dans.datavaultcli.api.ExportRequestDto;
import nl.knaw.dans.datavaultcli.client.ApiException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Callable;

@Command(name = "export",
         mixinStandardHelpOptions = true,
         description = {
             "Export OCFL objects to an OCFL storage root on the server, so that it can be validated by an independent tool, such as ocfl-validate.py "
                 + "(from ocfl-py) or rocfl. Give the object IDs, a file with object IDs, or --all. The storage root contains the objects as they were up to and including "
                 + "one layer (by default the newest layer below the top layer); newer layers are ignored. Exporting must be enabled in the "
                 + "configuration of the service.",
             "The export is done by an export job, which recalls archives from tape if needed; this can take hours or days. The job is printed as JSON. "
                 + "Only one export job can be unfinished at a time, and no layers can be reopened until it has finished. Follow it with "
                 + "'ocfl export status JOB-ID'." })
public class OcflExport implements Callable<Integer> {
    private final Context context;

    @Spec
    private CommandSpec spec;

    @Parameters(arity = "0..*", paramLabel = "ID", description = "The IDs of the objects to export.")
    private List<String> objectIds = new ArrayList<>();

    @Option(names = "--from-file", paramLabel = "FILE",
            description = "Read the IDs of the objects to export from FILE, one per line; '-' reads them from standard input. Blank lines are ignored.")
    private String fromFile;

    @Option(names = "--all", description = "Export all objects that exist up to and including the layer.")
    private boolean all;

    @Option(names = "--up-to-layer", paramLabel = "LAYER-ID",
            description = "The newest layer to take into account; it must not be the top layer. Default: the newest layer below the top layer.")
    private Long upToLayerId;

    public OcflExport(Context context) {
        this.context = context;
    }

    @Override
    public Integer call() {
        var selections = (objectIds.isEmpty() ? 0 : 1) + (fromFile == null ? 0 : 1) + (all ? 1 : 0);
        if (selections != 1) {
            throw new ParameterException(spec.commandLine(), "Give either object IDs, --from-file or --all");
        }
        try {
            var request = new ExportRequestDto().upToLayerId(upToLayerId);
            if (all) {
                request.all(true);
            }
            else {
                var ids = fromFile == null ? objectIds : readIds(fromFile);
                if (ids.isEmpty()) {
                    throw new IllegalArgumentException("No object IDs in " + fromFile);
                }
                request.objectIds(ids);
            }
            var job = context.getOcflApi().ocflExportJobsPost(request);
            System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(job));
            System.err.println(ExportMessages.created(job));
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ExportMessages.describeRequestError(e));
            return 1;
        }
        catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    /*
     * Duplicates are removed, keeping the order.
     */
    private static List<String> readIds(String file) throws IOException {
        List<String> lines;
        if (file.equals("-")) {
            lines = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).lines().toList();
        }
        else {
            lines = Files.readAllLines(Path.of(file), StandardCharsets.UTF_8);
        }
        var ids = new LinkedHashSet<String>();
        for (var line : lines) {
            var id = line.strip();
            if (!id.isEmpty()) {
                ids.add(id);
            }
        }
        return new ArrayList<>(ids);
    }
}
