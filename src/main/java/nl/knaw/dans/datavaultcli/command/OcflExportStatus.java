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
import nl.knaw.dans.datavaultcli.client.ApiException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

import java.util.UUID;
import java.util.concurrent.Callable;

@Command(name = "status",
         mixinStandardHelpOptions = true,
         description =
             "Print an export job as JSON, with its progress per layer, its warnings and, if it failed, why. A summary is printed to standard "
                 + "error.")
public class OcflExportStatus implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "JOB-ID", description = "The ID of the export job")
    private UUID jobId;

    public OcflExportStatus(Context context) {
        this.context = context;
    }

    @Override
    public Integer call() {
        try {
            var job = context.getOcflApi().ocflExportJobsJobIdGet(jobId);
            System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(job));
            System.err.println(ExportMessages.summarize(job));
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ExportMessages.describeJobError(e, jobId));
            return 1;
        }
        catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }
}
