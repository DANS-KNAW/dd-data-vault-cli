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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.dropwizard.util.Duration;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nl.knaw.dans.datavaultcli.client.ApiClient;
import nl.knaw.dans.datavaultcli.client.DefaultApi;
import nl.knaw.dans.datavaultcli.client.ObjectVersionPropertiesApi;
import nl.knaw.dans.datavaultcli.client.OcflApi;
import nl.knaw.dans.datavaultcli.command.ConsistencyCheck;
import nl.knaw.dans.datavaultcli.command.ConsistencyCheckGet;
import nl.knaw.dans.datavaultcli.command.ConsistencyCheckNew;
import nl.knaw.dans.datavaultcli.command.CopyBatch;
import nl.knaw.dans.datavaultcli.command.Import;
import nl.knaw.dans.datavaultcli.command.ImportCleanup;
import nl.knaw.dans.datavaultcli.command.ImportFindByBatch;
import nl.knaw.dans.datavaultcli.command.ImportList;
import nl.knaw.dans.datavaultcli.command.ImportRestageFailed;
import nl.knaw.dans.datavaultcli.command.ImportStart;
import nl.knaw.dans.datavaultcli.command.ImportStatus;
import nl.knaw.dans.datavaultcli.command.Layer;
import nl.knaw.dans.datavaultcli.command.LayerArchive;
import nl.knaw.dans.datavaultcli.command.LayerClose;
import nl.knaw.dans.datavaultcli.command.Itemstore;
import nl.knaw.dans.datavaultcli.command.ItemstoreCopyDirectoryInto;
import nl.knaw.dans.datavaultcli.command.ItemstoreCopyFileInto;
import nl.knaw.dans.datavaultcli.command.ItemstoreCopyFileOutOf;
import nl.knaw.dans.datavaultcli.command.ItemstoreCreateDirectory;
import nl.knaw.dans.datavaultcli.command.ItemstoreDeleteDirectory;
import nl.knaw.dans.datavaultcli.command.ItemstoreDeleteFile;
import nl.knaw.dans.datavaultcli.command.LayerGetIds;
import nl.knaw.dans.datavaultcli.command.LayerGetStatus;
import nl.knaw.dans.datavaultcli.command.LayerNew;
import nl.knaw.dans.datavaultcli.command.LayerDeleteEmpty;
import nl.knaw.dans.datavaultcli.command.LayerRearchive;
import nl.knaw.dans.datavaultcli.command.LayerReopen;
import nl.knaw.dans.datavaultcli.command.LayerTop;
import nl.knaw.dans.datavaultcli.command.ObjectProperty;
import nl.knaw.dans.datavaultcli.command.ObjectPropertyDelete;
import nl.knaw.dans.datavaultcli.command.ObjectPropertyGet;
import nl.knaw.dans.datavaultcli.command.ObjectPropertySet;
import nl.knaw.dans.datavaultcli.command.Ocfl;
import nl.knaw.dans.datavaultcli.command.OcflBlockObject;
import nl.knaw.dans.datavaultcli.command.OcflClearObjectBlock;
import nl.knaw.dans.datavaultcli.command.OcflDescribeObject;
import nl.knaw.dans.datavaultcli.command.OcflDescribeVersion;
import nl.knaw.dans.datavaultcli.command.OcflExport;
import nl.knaw.dans.datavaultcli.command.OcflExportCancel;
import nl.knaw.dans.datavaultcli.command.OcflExportDelete;
import nl.knaw.dans.datavaultcli.command.OcflExportList;
import nl.knaw.dans.datavaultcli.command.OcflExportStatus;
import nl.knaw.dans.datavaultcli.command.OcflGetExtensionFile;
import nl.knaw.dans.datavaultcli.command.OcflIsObjectBlocked;
import nl.knaw.dans.datavaultcli.command.OcflListExtensionFiles;
import nl.knaw.dans.datavaultcli.command.OcflListFiles;
import nl.knaw.dans.datavaultcli.command.OcflListObjects;
import nl.knaw.dans.datavaultcli.command.OcflPurgeObject;
import nl.knaw.dans.datavaultcli.command.OcflPurgeStatus;
import nl.knaw.dans.datavaultcli.config.DataVaultConfiguration;
import nl.knaw.dans.datavaultcli.config.ImportAreaConfig;
import nl.knaw.dans.datavaultcli.config.StorageRootConfig;
import nl.knaw.dans.lib.util.AbstractCommandLineApp;
import nl.knaw.dans.lib.util.ClientProxyBuilder;
import nl.knaw.dans.lib.util.ClientRetryStrategy;
import nl.knaw.dans.lib.util.PicocliVersionProvider;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Model.OptionSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Command(name = "data-vault",
         mixinStandardHelpOptions = true,
         versionProvider = PicocliVersionProvider.class,
         description = "Manage one or more Data Vault instances")
@Slf4j
public class DataVaultCli extends AbstractCommandLineApp<DataVaultConfiguration> implements Context {
    public static void main(String[] args) throws Exception {
        new DataVaultCli().run(args);
    }

    @Getter
    private final ObjectMapper objectMapper = new ObjectMapper();

    public String getName() {
        return "Data Vault CLI";
    }

    private Map<String, StorageRootConfig> storageRoots;

    private final Map<String, ClientProxy> clientProxies = new HashMap<>();

    private Map<String, ImportAreaConfig> importAreaConfigs;

    @Option(names = { "-r", "--storage-root" },
            description = "The storage root to execute the command on. Configured storage roots: ${COMPLETION-CANDIDATES}.",
            required = true)
    private String storageRoot;

    @Spec
    private CommandSpec spec;

    private boolean waitIfUnavailable;

    private Duration maxWait;

    @Option(names = { "-w", "--wait-if-unavailable" },
            arity = "0..1",
            paramLabel = "MAX-WAIT",
            description =
                "If the service is temporarily unavailable (e.g., during a moratorium on network actions towards the remote archive), wait as long as "
                    + "the service asks and then retry once, instead of failing at once. Optionally, the maximum time to wait (e.g., 20m, 1h); if the service asks "
                    + "for a longer wait, fail at once. Must come before the subcommand. Only has an effect on commands that send a GET request, i.e., commands that "
                    + "read information (e.g., layer status), except itemstore copy-file-out-of. It is ignored for other commands (e.g., layer reopen ID), which "
                    + "always fail at once. A command that sends both, such as layer reopen --for-object, waits only for its GET requests.")
    private void setWaitIfUnavailable(String value) {
        waitIfUnavailable = true;
        if (value == null || value.isBlank()) {
            maxWait = null;
            return;
        }
        try {
            maxWait = Duration.parse(value);
        }
        catch (IllegalArgumentException e) {
            throw new ParameterException(spec.commandLine(),
                "Invalid value for option '--wait-if-unavailable': '" + value + "' is not a duration (e.g., 20m, 1h)");
        }
    }

    @Override
    public DefaultApi getApi() {
        return getClientProxy().getDefaultApi();
    }

    @Override
    public OcflApi getOcflApi() {
        return getClientProxy().getOcflApi();
    }

    @Override
    public ObjectVersionPropertiesApi getObjectVersionPropertiesApi() {
        return getClientProxy().getObjectVersionPropertiesApi();
    }

    /*
     * The client proxies are created on first use, i.e., after the command line has been parsed, because the retry strategy depends on the options.
     */
    private ClientProxy getClientProxy() {
        if (storageRoots == null) {
            throw new IllegalStateException("getClientProxy() called before initialization.");
        }
        var config = storageRoots.get(this.storageRoot);
        if (config == null) {
            System.err.println("No storage root found for " + this.storageRoot);
            throw new IllegalArgumentException("No storage root found for " + this.storageRoot);
        }
        return clientProxies.computeIfAbsent(this.storageRoot, name -> createClientProxy(config));
    }

    ClientRetryStrategy createRetryStrategy(int maxIoRetries) {
        if (!waitIfUnavailable) {
            return ClientRetryStrategy.failFast(maxIoRetries);
        }
        return ClientRetryStrategy.waitIfUnavailable(maxIoRetries, maxWait == null ? null : maxWait.toJavaDuration(),
            wait -> System.err.printf("Service temporarily unavailable; retrying in %d seconds, as requested by the service%n", wait.toSeconds()));
    }

    private ClientProxy createClientProxy(StorageRootConfig config) {
        var service = config.getDataVaultService();
        var retryStrategy = createRetryStrategy(service.getHttpClient().getRetries());
        var defaultApi = new ClientProxyBuilder<ApiClient, DefaultApi>()
            .apiClientCtor(ApiClient::new)
            .basePath(service.getUrl())
            .httpClient(service.getHttpClient())
            .retryStrategy(retryStrategy)
            .proxyCtor(DefaultApi::new)
            .build();
        var ocflApi = new ClientProxyBuilder<ApiClient, OcflApi>()
            .apiClientCtor(ApiClient::new)
            .basePath(service.getUrl())
            .httpClient(service.getHttpClient())
            .retryStrategy(retryStrategy)
            .proxyCtor(OcflApi::new)
            .build();
        var objectVersionPropertiesApi = new ClientProxyBuilder<ApiClient, ObjectVersionPropertiesApi>()
            .apiClientCtor(ApiClient::new)
            .basePath(service.getUrl())
            .httpClient(service.getHttpClient())
            .retryStrategy(retryStrategy)
            .proxyCtor(ObjectVersionPropertiesApi::new)
            .build();
        return new ClientProxy(defaultApi, ocflApi, objectVersionPropertiesApi);
    }

    @Getter
    @RequiredArgsConstructor
    private static class ClientProxy {
        private final DefaultApi defaultApi;
        private final OcflApi ocflApi;
        private final ObjectVersionPropertiesApi objectVersionPropertiesApi;
    }

    @Override
    public ImportAreaConfig getImportAreaConfig() {
        if (importAreaConfigs == null) {
            throw new IllegalStateException("getImportAreaConfig() called before initialization.");
        }

        var config = importAreaConfigs.get(this.storageRoot);
        if (config == null) {
            System.err.println("No import area found for storage root " + this.storageRoot);
            throw new IllegalArgumentException("No import area found for storage root " + this.storageRoot);
        }
        return config;
    }

    @Override
    public void configureCommandLine(CommandLine commandLine, DataVaultConfiguration config) {
        log.debug("Configuring command line");
        storageRoots = config.getStorageRoots();
        fillImportAreaConfigs(config.getStorageRoots());
        addStorageRootCompletionCandidates(commandLine);
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        commandLine
            .addSubcommand(new CommandLine(new Import())
                .addSubcommand(new ImportStart(this))
                .addSubcommand(new ImportStatus(this))
                .addSubcommand(new ImportList(this))
                .addSubcommand(new ImportFindByBatch(this))
                .addSubcommand(new ImportRestageFailed(this))
                .addSubcommand(new ImportCleanup(this)))
            .addSubcommand(new CommandLine(new Layer())
                .addSubcommand(new LayerNew(this))
                .addSubcommand(new LayerGetIds(this))
                .addSubcommand(new LayerGetStatus(this))
                .addSubcommand(new LayerTop(this))
                .addSubcommand(new LayerArchive(this))
                .addSubcommand(new LayerReopen(this))
                .addSubcommand(new LayerClose(this))
                .addSubcommand(new LayerRearchive(this))
                .addSubcommand(new LayerDeleteEmpty(this)))
            .addSubcommand(new CommandLine(new Itemstore(this))
                .addSubcommand(new ItemstoreCreateDirectory(this))
                .addSubcommand(new ItemstoreDeleteDirectory(this))
                .addSubcommand(new ItemstoreDeleteFile(this))
                .addSubcommand(new ItemstoreCopyDirectoryInto(this))
                .addSubcommand(new ItemstoreCopyFileInto(this))
                .addSubcommand(new ItemstoreCopyFileOutOf(this)))
            .addSubcommand(new CopyBatch(this))
            .addSubcommand(new CommandLine(new ConsistencyCheck())
                .addSubcommand(new ConsistencyCheckNew(this))
                .addSubcommand(new ConsistencyCheckGet(this)))
            .addSubcommand(new CommandLine(new Ocfl())
                .addSubcommand(new OcflListObjects(this))
                .addSubcommand(new OcflIsObjectBlocked(this))
                .addSubcommand(new OcflBlockObject(this))
                .addSubcommand(new OcflClearObjectBlock(this))
                .addSubcommand(new OcflDescribeObject(this))
                .addSubcommand(new OcflDescribeVersion(this))
                .addSubcommand(new OcflListFiles(this))
                .addSubcommand(new OcflListExtensionFiles(this))
                .addSubcommand(new OcflGetExtensionFile(this))
                .addSubcommand(new OcflPurgeObject(this))
                .addSubcommand(new OcflPurgeStatus(this))
                .addSubcommand(new CommandLine(new OcflExport(this))
                    .addSubcommand(new OcflExportList(this))
                    .addSubcommand(new OcflExportStatus(this))
                    .addSubcommand(new OcflExportCancel(this))
                    .addSubcommand(new OcflExportDelete(this))))
            .addSubcommand(new CommandLine(new ObjectProperty())
                .addSubcommand(new ObjectPropertyGet(this))
                .addSubcommand(new ObjectPropertySet(this))
                .addSubcommand(new ObjectPropertyDelete(this)));
        // Arguments starting with '@' are taken literally, so that property values starting with '@' are not replaced by the contents of a file
        commandLine.setExpandAtFiles(false);
    }

    /*
     * The names of the storage roots are only known after the configuration has been loaded, so they cannot be set in the annotation. Picocli puts the
     * completion candidates in the script generated by generate-completion and in the description of the option. They do not restrict the values that are
     * accepted; an unknown storage root is reported when the command is executed.
     */
    private void addStorageRootCompletionCandidates(CommandLine commandLine) {
        var commandSpec = commandLine.getCommandSpec();
        var option = commandSpec.findOption("--storage-root");
        commandSpec.remove(option);
        commandSpec.addOption(OptionSpec.builder(option)
            .completionCandidates(new TreeSet<>(storageRoots.keySet()))
            .build());
    }

    private void fillImportAreaConfigs(Map<String, StorageRootConfig> storageRoots) {
        importAreaConfigs = storageRoots
            .entrySet()
            .stream()
            .map(e -> Map.entry(e.getKey(), e.getValue().getImportArea()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

}
