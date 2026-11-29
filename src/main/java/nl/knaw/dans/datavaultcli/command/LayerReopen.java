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

import com.fasterxml.jackson.core.JsonProcessingException;
import lombok.RequiredArgsConstructor;
import nl.knaw.dans.datavaultcli.Context;
import nl.knaw.dans.datavaultcli.client.ApiException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

import java.util.concurrent.Callable;

@Command(name = "reopen",
         mixinStandardHelpOptions = true,
         description = {
             "Request reopening of a CLOSED or ARCHIVED layer by id, and print the reopen job as JSON.",
             "Reopening is done asynchronously; an archived layer may first have to be recalled from tape, which can take hours. "
                 + "Use 'layer status ID' to follow the job (latestJob). A reopened layer must be closed ('layer close ID') and archived again ('layer rearchive ID') explicitly." })
@RequiredArgsConstructor
public class LayerReopen implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "ID", description = "Layer id (long)")
    private Long layerId;

    @Override
    public Integer call() {
        try {
            var job = context.getApi().layersIdReopenPost(layerId);
            System.err.println("Reopen request accepted for layer id: " + layerId);
            System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(job));
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ApiErrors.describe(e));
            return 1;
        }
        catch (JsonProcessingException e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }
}
