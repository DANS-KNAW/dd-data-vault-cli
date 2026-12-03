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

/**
 * Helpers for finding the layers that contain an OCFL object.
 */
final class ObjectLayers {
    private ObjectLayers() {
    }

    /**
     * Returns the path of the object root, relative to the storage root, as reported by the service. The CLI cannot compute it itself, because it
     * does not know the storage layout.
     *
     * @param context  the context
     * @param objectId the object id
     * @return the root path of the object
     * @throws IllegalArgumentException if the object does not exist
     * @throws IllegalStateException    if the service does not report the root path (i.e., it is older than this CLI)
     * @throws ApiException             if the request fails otherwise
     */
    static String getRootPath(Context context, String objectId) throws ApiException {
        try {
            var rootPath = context.getOcflApi().ocflObjectsIdDetailsGet(objectId).getRootPath();
            if (rootPath == null || rootPath.isBlank()) {
                throw new IllegalStateException("The service did not report the root path of object " + objectId + "; it may be older than this CLI");
            }
            return rootPath;
        }
        catch (ApiException e) {
            if (e.getCode() == 404) {
                throw new IllegalArgumentException("Object not found: " + objectId);
            }
            throw e;
        }
    }
}
