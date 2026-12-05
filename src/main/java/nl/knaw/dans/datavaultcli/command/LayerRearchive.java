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

import lombok.RequiredArgsConstructor;
import nl.knaw.dans.datavaultcli.Context;
import nl.knaw.dans.datavaultcli.client.ApiException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

import java.util.concurrent.Callable;

@Command(name = "rearchive",
         mixinStandardHelpOptions = true,
         description = {
             "Request archiving of a CLOSED layer by id, overwriting its existing archive, e.g., after reopening it.",
             "Archiving is done asynchronously. Use 'layer status ID' to follow the job (latestJob).",
             "The top layer cannot be rearchived: it is archived when a new top layer is created with 'layer new'." })
@RequiredArgsConstructor
public class LayerRearchive implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "ID", description = "Layer id (long)")
    private Long layerId;

    @Override
    public Integer call() {
        try {
            context.getApi().layersIdRearchivePost(layerId);
            System.err.println("Rearchive request accepted for layer id: " + layerId);
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ApiErrors.describe(e));
            return 1;
        }
    }
}
