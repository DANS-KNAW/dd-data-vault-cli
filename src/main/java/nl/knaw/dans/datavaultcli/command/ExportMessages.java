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

import nl.knaw.dans.datavaultcli.api.ExportBadRequestDto;
import nl.knaw.dans.datavaultcli.api.ExportConflictDto;
import nl.knaw.dans.datavaultcli.api.ExportJobDto;
import nl.knaw.dans.datavaultcli.api.LayerJobDto;
import nl.knaw.dans.datavaultcli.client.ApiException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class ExportMessages {
    private ExportMessages() {
    }

    /**
     * Returns a description of a refused export request: the message the server sent in the body of a 400 or 409 response with the objects or layers
     * it lists, otherwise the generic description.
     */
    static String describeRequestError(ApiException e) {
        var body = e.getResponseBody();
        if (body != null && (e.getCode() == 400 || e.getCode() == 409)) {
            try {
                if (e.getCode() == 400) {
                    var badRequest = LayerJson.mapper().readValue(body, ExportBadRequestDto.class);
                    if (badRequest.getMessage() != null) {
                        return join(badRequest.getMessage(),
                            list("Objects that do not exist", badRequest.getUnknownObjects()),
                            list("Objects without files up to the layer (created later)", badRequest.getObjectsWithoutFiles()));
                    }
                }
                else {
                    var conflict = LayerJson.mapper().readValue(body, ExportConflictDto.class);
                    if (conflict.getMessage() != null) {
                        var reopenJobs = conflict.getReopenJobs() == null ? null
                            : conflict.getReopenJobs().stream().map(ExportMessages::describe).toList();
                        return join(conflict.getMessage(),
                            list("Reopen jobs", reopenJobs),
                            list("Layers that are not ARCHIVED", conflict.getLayersNotArchived()));
                    }
                }
            }
            catch (Exception ignored) {
                // Fall back to the generic description
            }
        }
        return ApiErrors.describe(e);
    }

    /**
     * Returns a description of an error from a request about an existing job.
     */
    static String describeJobError(ApiException e, UUID jobId) {
        return e.getCode() == 404 ? "Export job not found: " + jobId : ApiErrors.describe(e);
    }

    /**
     * Returns what the user needs to know about a newly created job.
     */
    static String created(ExportJobDto job) {
        var lines = new ArrayList<String>();
        lines.add("Export job " + job.getId() + " created for " + objects(job) + ", as they were up to and including layer " + job.getUpToLayerId()
            + " (the state at " + job.getStateAt() + ").");
        lines.add("Storage root: " + job.getStorageRoot());
        var changedLater = job.getObjectsChangedLater();
        if (changedLater != null && !changedLater.isEmpty()) {
            lines.add(
                changedLater.size() + " of the objects have changes in newer layers, which are not exported: " + String.join(", ", changedLater));
        }
        lines.add("Follow it with 'ocfl export status " + job.getId() + "'.");
        return String.join("\n", lines);
    }

    /**
     * Returns a one-paragraph summary of the state of a job.
     */
    static String summarize(ExportJobDto job) {
        var summary = new StringBuilder("Export job " + job.getId() + " (" + objects(job) + ", up to layer " + job.getUpToLayerId() + ") is "
            + job.getState());
        if (job.getState() == ExportJobDto.StateEnum.RUNNING && job.getPhase() != null) {
            summary.append(" (").append(job.getPhase()).append(")");
        }
        if (job.getLayerCount() != null) {
            summary.append("; ").append(job.getLayersDone() == null ? 0 : job.getLayersDone()).append(" of ").append(job.getLayerCount())
                .append(" layers done, ").append(job.getFileCount()).append(" files");
        }
        if (job.getWarnings() != null && !job.getWarnings().isEmpty()) {
            summary.append("; ").append(job.getWarnings().size()).append(" warnings");
        }
        summary.append(".");
        if (job.getMessage() != null) {
            summary.append(" ").append(job.getMessage());
        }
        if (Boolean.FALSE.equals(job.getDirectoryExists())) {
            summary.append(" The directory of the job no longer exists.");
        }
        return summary.toString();
    }

    private static String objects(ExportJobDto job) {
        return Boolean.TRUE.equals(job.getAllObjects()) ? "all objects" : job.getObjectCount() + " objects";
    }

    private static String describe(LayerJobDto job) {
        return job.getType() + " of layer " + job.getLayerId() + " (" + job.getStatus() + ")";
    }

    private static String list(String label, List<?> items) {
        return items == null || items.isEmpty() ? null : label + ": " + String.join(", ", items.stream().map(String::valueOf).toList());
    }

    private static String join(String message, String... details) {
        var lines = new ArrayList<String>();
        lines.add(message);
        for (var detail : details) {
            if (detail != null) {
                lines.add(detail);
            }
        }
        return String.join("\n", lines);
    }
}
