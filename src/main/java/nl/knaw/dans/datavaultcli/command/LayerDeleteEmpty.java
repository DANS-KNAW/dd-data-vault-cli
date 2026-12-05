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
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;

@Command(name = "delete-empty",
         mixinStandardHelpOptions = true,
         description = {
             "Delete a layer that contains no items, e.g., because a purge has emptied it: its archive, its staging directory and its records.",
             "This cannot be undone. Only an OPEN or CLOSED layer that is not the top layer can be deleted. If the deletion is interrupted, run the command again." })
@RequiredArgsConstructor
public class LayerDeleteEmpty implements Callable<Integer> {
    private final Context context;

    @Parameters(index = "0", paramLabel = "ID", description = "Layer id (long)")
    private Long layerId;

    @Option(names = "--yes", description = "Do not ask for confirmation.")
    private boolean yes;

    @Override
    public Integer call() {
        try {
            if (!yes && !confirmed()) {
                System.err.println("Not confirmed; nothing done.");
                return 1;
            }
            context.getApi().layersIdDeleteEmpty(layerId);
            System.err.println("Deleted layer with id: " + layerId);
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ApiErrors.describe(e));
            return 1;
        }
        catch (IOException e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    private boolean confirmed() throws IOException {
        System.err.print("This permanently deletes layer " + layerId + ", including its archive. Type the layer ID to confirm: ");
        System.err.flush();
        var answer = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        return answer != null && answer.strip().equals(layerId.toString());
    }
}
