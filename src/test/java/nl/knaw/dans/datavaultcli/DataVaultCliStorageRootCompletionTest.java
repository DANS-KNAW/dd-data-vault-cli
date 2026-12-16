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
package nl.knaw.dans.datavaultcli;

import nl.knaw.dans.datavaultcli.config.DataVaultConfiguration;
import nl.knaw.dans.datavaultcli.config.ImportAreaConfig;
import nl.knaw.dans.datavaultcli.config.StorageRootConfig;
import org.junit.jupiter.api.Test;
import picocli.AutoComplete;
import picocli.CommandLine;

import java.util.Arrays;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DataVaultCliStorageRootCompletionTest {

    private static CommandLine commandLineWithStorageRoots(String... names) {
        var config = new DataVaultConfiguration();
        config.setStorageRoots(Arrays.stream(names).collect(Collectors.toMap(Function.identity(), name -> {
            var storageRoot = new StorageRootConfig();
            storageRoot.setImportArea(new ImportAreaConfig());
            return storageRoot;
        })));
        var cli = new DataVaultCli();
        var commandLine = new CommandLine(cli);
        cli.configureCommandLine(commandLine, config);
        return commandLine;
    }

    @Test
    void the_configured_storage_roots_are_the_completion_candidates_of_the_storage_root_option() {
        var commandLine = commandLineWithStorageRoots("vault2", "vault1");

        var option = commandLine.getCommandSpec().findOption("-r");

        assertThat(option.completionCandidates()).containsExactly("vault1", "vault2");
    }

    @Test
    void the_generated_completion_script_completes_the_configured_storage_roots() {
        var commandLine = commandLineWithStorageRoots("vault2", "vault1");

        var script = AutoComplete.bash("data-vault", commandLine);

        assertThat(script).contains("storageRoot_option_args=(\"vault1\" \"vault2\")");
    }

    @Test
    void the_help_lists_the_configured_storage_roots() {
        var commandLine = commandLineWithStorageRoots("vault2", "vault1");

        // The help wraps the description, so compare it without the line breaks and the indentation
        assertThat(commandLine.getUsageMessage().replaceAll("\\s+", " ")).contains("Configured storage roots: vault1, vault2.");
    }

    @Test
    void an_unconfigured_storage_root_is_still_accepted_by_the_parser() {
        var commandLine = commandLineWithStorageRoots("vault1");

        var result = commandLine.parseArgs("-r", "unknown", "layer", "top");

        // The option is bound to the field of the original option, so the value read through it is the value of that field
        assertThat(commandLine.getCommandSpec().findOption("-r").<String> getValue()).isEqualTo("unknown");
        assertThat(result.subcommand().commandSpec().name()).isEqualTo("layer");
    }
}
