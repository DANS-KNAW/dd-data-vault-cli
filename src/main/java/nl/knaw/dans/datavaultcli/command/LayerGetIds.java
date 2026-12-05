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
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import nl.knaw.dans.datavaultcli.Context;
import nl.knaw.dans.datavaultcli.client.ApiException;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.util.ArrayList;
import java.util.concurrent.Callable;

@Command(name = "list-ids",
         mixinStandardHelpOptions = true,
         description = {
             "List layer IDs, in ascending order, as a JSON array.",
             "Without options, all layers are listed. The state options can be combined: a layer is listed if it is in any of the given states. The state is "
                 + "determined without contacting the remote archive. With --for-object, only the layers that contain anything of the object are listed, e.g., "
                 + "to see which layers a purge of the object will change. Combined with state options, both conditions apply; for example, "
                 + "'--for-object ID --archived' lists the layers of the object that still have to be recalled.",
             "--top lists only the top layer, --exclude-top all layers but the top layer; combined with other options, all conditions apply. For example, "
                 + "'--open --exclude-top' lists the reopened layers. Use 'layer top' to print the id of the top layer without brackets, for use in scripts." })
@RequiredArgsConstructor
public class LayerGetIds implements Callable<Integer> {
    private final Context context;

    @Option(names = "--open", description = "List the OPEN layers.")
    private boolean open;

    @Option(names = "--closed", description = "List the CLOSED layers.")
    private boolean closed;

    @Option(names = "--archived", description = "List the ARCHIVED layers.")
    private boolean archived;

    @Option(names = "--for-object", paramLabel = "OBJECT-ID", description = "Only list the layers that contain anything of this OCFL object.")
    private String objectId;

    @ArgGroup
    private TopLayerSelection topLayerSelection;

    static class TopLayerSelection {
        @Option(names = "--top", required = true, description = "Only list the top layer.")
        boolean top;

        @Option(names = "--exclude-top", required = true, description = "Do not list the top layer.")
        boolean excludeTop;
    }

    @Override
    public Integer call() {
        try {
            var states = new ArrayList<String>();
            if (open) {
                states.add("OPEN");
            }
            if (closed) {
                states.add("CLOSED");
            }
            if (archived) {
                states.add("ARCHIVED");
            }
            var path = objectId == null ? null : ObjectLayers.getRootPath(context, objectId);
            var ids = context.getApi().layersIdsGet(states.isEmpty() ? null : states, path);
            if (topLayerSelection != null) {
                // The top layer is looked up after the list, so that a new top layer created in between is not missed by --exclude-top
                var topLayerId = context.getApi().layersTopGet().getLayerId();
                ids = ids.stream().filter(id -> id.equals(topLayerId) == topLayerSelection.top).toList();
            }
            System.out.println(new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(ids));
            return 0;
        }
        catch (ApiException e) {
            System.err.println("Error: " + ApiErrors.describe(e));
            return 1;
        }
        catch (JsonProcessingException | IllegalArgumentException | IllegalStateException e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }
}
