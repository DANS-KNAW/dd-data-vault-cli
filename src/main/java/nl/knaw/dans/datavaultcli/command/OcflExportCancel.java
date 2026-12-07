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

@Command(name = "cancel",
         mixinStandardHelpOptions = true,
         description =
             "Cancel an unfinished export job. The job stops waiting for recalls (recalls already requested are not withdrawn), stops running "
                 + "downloads and extractions, deletes its directory and then becomes CANCELLED. The job is printed as JSON.")
public class OcflExportCancel implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "JOB-ID", description = "The ID of the export job")
    private UUID jobId;

    public OcflExportCancel(Context context) {
        this.context = context;
    }

    @Override
    public Integer call() {
        try {
            var job = context.getOcflApi().ocflExportJobsJobIdCancelPost(jobId);
            System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(job));
            System.err.println(
                "Export job " + jobId + " is being cancelled. Follow it with 'ocfl export status " + jobId + "' until it is CANCELLED.");
            return 0;
        }
        catch (ApiException e) {
            if (e.getCode() == 409) {
                System.err.println("Error: export job " + jobId + " has already finished; delete it with 'ocfl export delete " + jobId + "'");
            }
            else {
                System.err.println("Error: " + ExportMessages.describeJobError(e, jobId));
            }
            return 1;
        }
        catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }
}
