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
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.util.concurrent.Callable;

@Command(name = "purge-status",
         mixinStandardHelpOptions = true,
         description =
             "Print the latest purge job for an object as JSON, or all its purge jobs (newest first) with --all. A finished job lists the layers "
                 + "to close and rearchive and the layers that ended up empty (stage 3 of the purge procedure). Also works after the "
                 + "object has been purged.")
public class OcflPurgeStatus implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "ID", description = "Object ID")
    private String objectId;

    @Option(names = "--all", description = "Print all purge jobs for the object, newest first.")
    private boolean all;

    public OcflPurgeStatus(Context context) {
        this.context = context;
    }

    @Override
    public Integer call() {
        try {
            var jobs = context.getOcflApi().ocflObjectsIdPurgeJobsGet(objectId);
            if (jobs.isEmpty()) {
                System.err.println("No purge jobs for object " + objectId);
                return 1;
            }
            var writer = LayerJson.mapper().writerWithDefaultPrettyPrinter();
            System.out.println(all ? writer.writeValueAsString(jobs) : writer.writeValueAsString(jobs.get(0)));
            System.err.println(PurgeMessages.summarize(jobs.get(0)));
            if (jobs.get(0).getResult() != null) {
                System.err.println(PurgeMessages.STAGE_3);
            }
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ApiErrors.describe(e));
            return 1;
        }
        catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }
}
