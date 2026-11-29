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

@Command(name = "close",
         mixinStandardHelpOptions = true,
         description = {
             "Close an OPEN layer by id, e.g., a reopened layer that is to be archived again with 'layer rearchive'.",
             "Do not close the top layer: no new content can be written until a new top layer is created with 'layer new'." })
@RequiredArgsConstructor
public class LayerClose implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "ID", description = "Layer id (long)")
    private Long layerId;

    @Override
    public Integer call() {
        try {
            context.getApi().layersIdClosePost(layerId);
            System.err.println("Closed layer with id: " + layerId);
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ApiErrors.describe(e));
            return 1;
        }
    }
}
