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
import nl.knaw.dans.datavaultcli.api.PurgeJobDto;
import nl.knaw.dans.datavaultcli.api.PurgeRequestDto;
import nl.knaw.dans.datavaultcli.client.ApiException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;

@Command(name = "purge-object",
         mixinStandardHelpOptions = true,
         description = {
             "Purge an OCFL object: remove it from every layer of the vault and from the bookkeeping of the vault. This cannot be undone. "
                 + "This is stage 2 of the purge procedure: the object must be blocked and every layer that contains it must be OPEN "
                 + "('layer reopen --for-object ID'). The purge must be enabled in the configuration of the service.",
             "The purge is done by a purge job; the job is printed as JSON. No imports run while it runs. The purge is recorded with its reason in "
                 + "changelog.txt in the storage root. Afterwards, the changed layers, including the layers that ended up "
                 + "empty, must be closed and rearchived (stage 3)." })
public class OcflPurgeObject implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "ID", description = "Object ID")
    private String objectId;

    @Option(names = "--reason", required = true, paramLabel = "TEXT",
            description = "Why the object is purged, for example with a reference to the approval (ticket number). Recorded in changelog.txt.")
    private String reason;

    @Option(names = "--yes", description = "Do not ask for confirmation.")
    private boolean yes;

    @Option(names = "--wait", description = "Wait until the purge job has finished. Exits with 0 if it succeeded and with 1 if it failed.")
    private boolean waitForJob;

    @Option(names = "--poll-interval-ms", hidden = true, defaultValue = "5000", description = "How often to check the job with --wait.")
    private long pollIntervalMs;

    public OcflPurgeObject(Context context) {
        this.context = context;
    }

    @Override
    public Integer call() {
        try {
            if (reason.isBlank()) {
                throw new IllegalArgumentException("The reason must not be blank");
            }
            if (!yes && !confirmed()) {
                System.err.println("Not confirmed; nothing done.");
                return 1;
            }
            var job = context.getOcflApi().ocflObjectsIdPurgePost(objectId, new PurgeRequestDto().reason(reason));
            System.err.println(
                "Purge job " + job.getId() + " started for object " + objectId + ". Follow it with 'ocfl purge-status " + objectId + "'.");
            if (waitForJob) {
                job = waitUntilFinished(job);
            }
            System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(job));
            if (waitForJob) {
                System.err.println(PurgeMessages.summarize(job));
            }
            System.err.println(PurgeMessages.STAGE_3);
            return waitForJob && job.getResult() != PurgeJobDto.ResultEnum.SUCCESS ? 1 : 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + (e.getCode() == 404 ? "Object not found: " + objectId : PurgeMessages.describe(e)));
            return 1;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Error: interrupted while waiting for the purge job");
            return 1;
        }
        catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    private boolean confirmed() throws IOException {
        System.err.print("This permanently removes object " + objectId + " from the vault. Type the object ID to confirm: ");
        System.err.flush();
        var answer = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        return answer != null && answer.strip().equals(objectId);
    }

    private PurgeJobDto waitUntilFinished(PurgeJobDto job) throws ApiException, InterruptedException {
        var current = job;
        while (current.getFinished() == null) {
            Thread.sleep(pollIntervalMs);
            current = context.getOcflApi().ocflPurgeJobsJobIdGet(current.getId());
        }
        return current;
    }
}
