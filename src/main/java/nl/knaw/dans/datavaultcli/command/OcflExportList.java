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

import java.util.LinkedHashMap;
import java.util.concurrent.Callable;

@Command(name = "list",
         mixinStandardHelpOptions = true,
         description =
             "List the export jobs as JSON, newest first: for each job its ID, state, the objects and layer it exports, when it was created and "
                 + "finished, its storage root and whether its directory still exists.")
public class OcflExportList implements Callable<Integer> {
    private final Context context;

    @Option(names = "--full", description = "Print the jobs as the service returns them, including their warnings.")
    private boolean full;

    public OcflExportList(Context context) {
        this.context = context;
    }

    @Override
    public Integer call() {
        try {
            var jobs = context.getOcflApi().ocflExportJobsGet();
            Object result = jobs;
            if (!full) {
                result = jobs.stream().map(job -> {
                    var fields = new LinkedHashMap<String, Object>();
                    fields.put("id", job.getId());
                    fields.put("state", job.getState());
                    fields.put("objects", Boolean.TRUE.equals(job.getAllObjects()) ? "all" : job.getObjectCount());
                    fields.put("upToLayerId", job.getUpToLayerId());
                    fields.put("created", job.getCreated());
                    fields.put("finished", job.getFinished());
                    fields.put("storageRoot", job.getStorageRoot());
                    fields.put("directoryExists", job.getDirectoryExists());
                    return fields;
                }).toList();
            }
            System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(result));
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
