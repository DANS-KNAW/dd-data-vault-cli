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
import picocli.CommandLine.Command;

@Command(name = "block-object",
         mixinStandardHelpOptions = true,
         description = "Block an object, so that the import of new versions of it is refused until the block is cleared with 'clear-object-block'. "
             + "Required before the object can be purged. Blocking an object that is already blocked succeeds as well.")
public class OcflBlockObject extends OcflObjectBlockCommand {
    public OcflBlockObject(Context context) {
        super(context);
    }

    @Override
    void execute(String objectId) throws Exception {
        context.getOcflApi().ocflObjectsIdBlockedPut(objectId);
        System.err.println("Object is blocked: " + objectId);
    }
}
