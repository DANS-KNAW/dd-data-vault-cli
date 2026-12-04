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

import nl.knaw.dans.datavaultcli.api.PurgeConflictDto;
import nl.knaw.dans.datavaultcli.api.PurgeJobDto;
import nl.knaw.dans.datavaultcli.client.ApiException;

import java.util.List;

final class PurgeMessages {
    static final String STAGE_3 =
        "Afterwards, close and rearchive the layers to rearchive and the empty layers ('layer close ID', 'layer rearchive ID'), "
            + "so that their archives no longer contain the object (stage 3 of the purge procedure; deleting empty layers is not supported yet).";

    private PurgeMessages() {
    }

    /**
     * Returns a description of a refused purge request: the message of the conflict, if the server sent one, otherwise the generic description.
     */
    static String describe(ApiException e) {
        if (e.getCode() == 409 && e.getResponseBody() != null) {
            try {
                var conflict = LayerJson.mapper().readValue(e.getResponseBody(), PurgeConflictDto.class);
                if (conflict.getMessage() != null) {
                    return conflict.getMessage();
                }
            }
            catch (Exception ignored) {
                // Fall back to the generic description
            }
        }
        return ApiErrors.describe(e);
    }

    /**
     * Returns a summary of a finished purge job, or a remark that it is not finished yet.
     */
    static String summarize(PurgeJobDto job) {
        if (job.getFinished() == null) {
            return "Purge job " + job.getId() + " for object " + job.getObjectId() + " has not finished yet. Follow it with 'ocfl purge-status "
                + job.getObjectId() + "'.";
        }
        if (job.getResult() == PurgeJobDto.ResultEnum.SUCCESS) {
            return "Purge job " + job.getId() + " for object " + job.getObjectId() + " succeeded. Layers to close and rearchive: "
                + format(job.getLayersToRearchive()) + ". Empty layers: " + format(job.getEmptyLayers()) + ".";
        }
        return "Purge job " + job.getId() + " for object " + job.getObjectId() + " failed: " + job.getMessage();
    }

    private static String format(List<Long> layerIds) {
        return layerIds == null || layerIds.isEmpty() ? "none" : layerIds.toString();
    }
}
