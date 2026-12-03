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
import nl.knaw.dans.datavaultcli.api.LayerStatusDto;
import nl.knaw.dans.datavaultcli.client.ApiException;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

import java.util.ArrayList;
import java.util.concurrent.Callable;

@Command(name = "reopen",
         mixinStandardHelpOptions = true,
         description = {
             "Request reopening of a CLOSED or ARCHIVED layer by id, and print the reopen job as JSON.",
             "Reopening is done asynchronously; an archived layer may first have to be recalled from tape, which can take hours. "
                 + "Use 'layer status ID' to follow the job (latestJob). A reopened layer must be closed ('layer close ID') and archived again ('layer rearchive ID') explicitly.",
             "With --for-object instead of an id: prepare the purge of an OCFL object by reopening every layer that contains anything of it. The object is "
                 + "blocked first (unless --leave-unblocked is given), so that no new versions of it are imported; it stays blocked until it is purged or the "
                 + "block is cleared with 'ocfl clear-object-block'. Then reopening is requested for each layer of the object that is not OPEN. The layers are "
                 + "printed as a JSON array of layer statuses, each with its reopen job as latestJob if one was requested; a summary goes to stderr. Repeat the "
                 + "command to follow the progress: a repeated request returns the unfinished reopen job. When all layers are OPEN, the object can be purged. "
                 + "Afterwards, the reopened layers must be closed and archived again." })
@RequiredArgsConstructor
public class LayerReopen implements Callable<Integer> {
    private final Context context;

    @Spec
    private CommandSpec spec;

    @ArgGroup(exclusive = true, multiplicity = "1")
    private Target target;

    static class Target {
        @Parameters(index = "0", paramLabel = "ID", description = "Layer id (long)")
        private Long layerId;

        @Option(names = "--for-object", paramLabel = "OBJECT-ID", description = "Reopen all layers that contain anything of this OCFL object.")
        private String objectId;
    }

    @Option(names = "--leave-unblocked",
            description =
                "With --for-object: do not block the object, so that new versions can still be imported while the layers are being reopened. "
                    + "The object must then be blocked with 'ocfl block-object' before it can be purged.")
    private boolean leaveUnblocked;

    @Override
    public Integer call() {
        if (leaveUnblocked && target.objectId == null) {
            throw new ParameterException(spec.commandLine(), "--leave-unblocked can only be used with --for-object");
        }
        try {
            return target.objectId == null ? reopenLayer(target.layerId) : reopenLayersOfObject(target.objectId);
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

    private int reopenLayer(long layerId) throws ApiException, JsonProcessingException {
        var job = context.getApi().layersIdReopenPost(layerId);
        System.err.println("Reopen request accepted for layer id: " + layerId);
        System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(job));
        return 0;
    }

    private int reopenLayersOfObject(String objectId) throws ApiException, JsonProcessingException {
        if (!leaveUnblocked) {
            try {
                context.getOcflApi().ocflObjectsIdBlockedPut(objectId);
            }
            catch (ApiException e) {
                if (e.getCode() == 404) {
                    throw new IllegalArgumentException("Object not found: " + objectId);
                }
                throw e;
            }
            System.err.println("Object is blocked: " + objectId);
        }
        var api = context.getApi();
        var layerIds = api.layersIdsGet(null, ObjectLayers.getRootPath(context, objectId));
        var layers = new ArrayList<LayerStatusDto>();
        int open = 0;
        int requested = 0;
        int failed = 0;
        for (var layerId : layerIds) {
            var layer = api.layersIdGet(layerId);
            if (layer.getStatus() == LayerStatusDto.StatusEnum.OPEN) {
                open++;
            }
            else {
                try {
                    // Returns the unfinished reopen job if there is one already
                    layer.latestJob(api.layersIdReopenPost(layerId));
                    requested++;
                }
                catch (ApiException e) {
                    System.err.println("Error: reopening layer " + layerId + " failed: " + ApiErrors.describe(e));
                    failed++;
                }
            }
            layers.add(layer);
        }
        System.out.println(LayerJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(layers));
        System.err.printf("Object %s is in %d layer(s): %d OPEN, %d with a reopen job%s.%n", objectId, layers.size(), open, requested,
            failed == 0 ? "" : ", " + failed + " for which reopening failed");
        if (requested > 0) {
            System.err.println(
                "Each reopened layer needs disk space on the server, for the downloaded archive (localTransferRoot) and the unpacked layer "
                    + "(stagingRoot), until it is closed and rearchived.");
        }
        if (open == layers.size()) {
            System.err.println("All layers of the object are OPEN: the object can be purged.");
        }
        else {
            System.err.println("Not all layers of the object are OPEN yet: repeat this command to follow the progress.");
        }
        return failed == 0 ? 0 : 1;
    }
}
