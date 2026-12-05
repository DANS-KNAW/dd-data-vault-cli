Description
===========

This package provides the `data-vault` command, to interact with the `dd-data-vault` service via its [REST API]{:target=_blank}.

[REST API]: https://dans-knaw.github.io/dd-data-vault/swagger-ui/

### Import jobs

`data-vault -r ROOT import list` returns a JSON array of import jobs. Combine `--pending`, `--running`, `--success`, and `--failed` to select statuses; without flags all statuses are included. Use a positive `--limit` and optionally a nonnegative `--offset` to select a page; offset requires limit and defaults to zero. Results are ordered by creation time and job ID.

`data-vault -r ROOT import find-by-batch BATCH` finds jobs for the exact batch path. The path may be relative to the server's configured `dataVault.ingest.inbox` or absolute within that inbox; paths outside it are rejected. Path normalization is lexical and does not resolve symlinks.

Both commands output all job attributes by default. Use `--short` for objects containing only `uuid`, `batch`, and `status`. Empty results are `[]`; errors go to standard error and return a nonzero exit status.

### OCFL objects

`data-vault -r ROOT ocfl list-objects` returns a JSON array of object IDs, fetching every page by default. By default it includes both blocked and unblocked, and both ingested and uningested objects. Use `--blocked` or `--unblocked` to filter by block status, and independently use `--ingested` or `--uningested` to filter by ingestion status. The options within each pair are mutually exclusive. Supplying `--limit` or `--offset` returns only one page; the defaults are 100 and 0 respectively.

`data-vault -r ROOT ocfl block-object ID` blocks the object, so that the import of new versions of it is refused until the block is cleared, and writes `Object is blocked: ID` to standard error. Blocking an object that is already blocked succeeds as well. An object must be blocked before it can be purged.

`data-vault -r ROOT ocfl is-object-blocked ID` prints the blocked status as a JSON boolean on standard output. `data-vault -r ROOT ocfl clear-object-block ID` clears the block and writes `Object is unblocked: ID` to standard error, with no standard output. Either command accepts `-` or an omitted ID to read one ID from standard input. Errors are written to standard error and return a nonzero exit status.

### Layers

`data-vault -r ROOT layer list-ids` prints the ids of the layers as a JSON array, in ascending order. `--open`, `--closed` and `--archived` select layers in that state; they can be combined, and a layer is then listed if it is in any of the given states. The state is determined without contacting the remote archive. `--for-object ID` selects the layers that contain anything of the OCFL object `ID`; combined with state options, both conditions apply. For example, `layer list-ids --for-object ID --archived` lists the layers of the object that would still have to be recalled from tape. `--top` selects only the top layer and `--exclude-top` all layers but the top layer; they cannot be combined with each other, but can be combined with the other options. For example, `layer list-ids --open --exclude-top` lists the reopened layers.

`data-vault -r ROOT layer top` prints the id of the top layer, and nothing else, for use in scripts. `layer status top` prints its complete status.

### Reopening the layers of an object

Purging an object from the vault starts by reopening every layer that contains anything of it. The whole procedure, with its three stages, is described in [Purging objects](https://dans-knaw.github.io/dd-data-vault/purge/) in the documentation of the service; this section and the next describe the commands. `data-vault -r ROOT layer reopen --for-object ID`:

1. blocks the object, so that no new versions of it are imported until the purge (with `--leave-unblocked`, it does not; the object must then be blocked with `ocfl block-object` before the purge);
2. finds the layers that contain anything of the object, and requests reopening of each one that is not `OPEN`;
3. prints the layers as a JSON array of layer statuses on standard output, each with its reopen job as `latestJob` if one was requested, and a summary on standard error. If reopening was requested for any layer, the summary reminds you that each reopened layer needs disk space on the server, for the downloaded archive (`localTransferRoot`) and the unpacked layer (`stagingRoot`), until it is closed and rearchived.

Check the free disk space on the server before you start: `layer list-ids --for-object ID --archived` shows how many layers will have to be downloaded and unpacked. Reopening an archived layer can take hours, because the archive may have to be recalled from tape. Repeat the command to follow the progress: a repeated request returns the unfinished reopen job, so nothing is requested twice. For a layer whose reopen job has failed (see its `latestJob`), a repeated command requests a new reopen job. When the summary reports that all layers are `OPEN`, the object can be purged (see below). The object stays blocked until it is purged or the block is cleared with `ocfl clear-object-block` (e.g., when the purge is abandoned). The reopened layers must be closed and archived again afterwards (`layer close ID`, `layer rearchive ID`), except the layers that the purge has left empty, which are deleted (`layer delete-empty ID`); see below.

### Purging an object

When all layers of the object are `OPEN` and the purge has been approved, `data-vault -r ROOT ocfl purge-object ID --reason TEXT` purges the object: it is removed from every layer of the vault and its record is removed from the bookkeeping of the vault (which also removes the block). This cannot be undone. The command asks you to confirm by typing the object ID, unless `--yes` is given. The reason is required (refer to the approval, e.g., a ticket number); it is recorded, with the date and time and the object ID, in `changelog.txt` in the root of the storage root.

The purge is done by a purge job on the server, one at a time; no imports run during a purge job, and `layer new` waits until it has finished. The command prints the job as JSON on standard output. With `--wait` it waits until the job has finished, prints the finished job and exits with 0 if it succeeded and 1 if it failed. `data-vault -r ROOT ocfl purge-status ID` prints the latest purge job for the object (all jobs, newest first, with `--all`), also after the object has been purged.

The request is refused, and nothing is changed, if purging is disabled in the configuration of the service (`dataVault.purge.enabled`), if the object does not exist or is not blocked, if there is an unfinished purge job for the object, or if not every layer that contains the object is `OPEN`. The job repeats these checks before it purges, so it fails without changes if, for example, a layer was closed in the meantime: do not close layers while a purge job runs. A purge job that fails halfway can be repeated with the same command. Disabling purging only stops new requests: a purge job that was already requested is still run and finished, also after a restart of the service.

A finished job lists the layers from which the object was removed, other than the top layer: `layersToRearchive` still contain other items and must be closed and rearchived (`layer close ID`, `layer rearchive ID`); `emptyLayers` contain nothing anymore and must be deleted (`layer delete-empty ID`), which also deletes their archives; they cannot be rearchived. After the purge, an object with the same ID can be imported again; it starts at version 1.

### Restaging failed imports

Run `data-vault -r <root> import restage-failed <selector>` to restore failed object directories in the inbox without starting a new import job. The selector is an import job UUID or a batch path relative to or contained in the inbox. Prefix a UUID-shaped batch name with `./` to select it as a path. Missing or empty failed directories are no-ops; filesystem failures can leave a batch partially restaged. Messages and errors are written to stderr.

### Object version properties

Object version properties are modifiable attributes of an OCFL object version, as defined by the [object-version-properties]{:target=_blank} extension. The
`object-property` commands get and change them through the service, which validates every change against the property registry of the storage root before
it is stored. The main use case is deaccessioning a dataset version.

`data-vault -r ROOT object-property get -i ID [-v VERSION] [NAME]` prints the value of the property as JSON on standard output. Without `NAME` it prints all
properties of the version. `VERSION` may be given as `1` or `v1` and defaults to `latest`.

`data-vault -r ROOT object-property set -i ID -v VERSION NAME VALUE` adds the property or replaces its value. Use `--from-file FILE` instead of `VALUE` to
read the value from a file; trailing whitespace, such as a final newline, is removed. A value is interpreted as follows:

* A value that starts with `{` or `[` is parsed as JSON. If it is not valid JSON, the command fails before anything is sent to the service.
* Any other value is taken as a string, so `1.0` is stored as the string `"1.0"`.
* With `--json` every value is parsed as JSON. Use this for numbers and booleans, and quote strings: `'"foo"'`.

`data-vault -r ROOT object-property set -f CSV_FILE` sets a batch of properties. The CSV file must have a header with the columns `OBJECT_ID`,
`OBJECT_VERSION_NR`, `PROPERTY` and `VALUE`. Values are interpreted as above; `--from-file` cannot be used in this mode. Each row is set separately: a row
that fails is reported on standard error and the remaining rows are still processed. The command returns a nonzero exit status if any row failed.

`data-vault -r ROOT object-property delete -i ID -v VERSION NAME` removes the property from the version.

The service refuses a change if the resulting properties of the version do not conform to the property registry: an unknown property, a value of the
wrong type, a missing required sub-property, or the removal of a required property. The reason is printed on standard error. Note that the whole version is
checked, so a version that already lacks a required property cannot be changed until that property is set. Properties are set per version: setting a
property on version 1 does not change later versions.

Example: deaccession version 1 of a dataset, and reaccession it again.

```bash
echo '{"datetime": "2026-08-04T14:37:52Z", "reason": "Invalid dataset" }' > details.txt
data-vault -r ROOT object-property set --identifier urn:nbn:nl:ui:13-xxx --version 1 deaccessioned --from-file details.txt
data-vault -r ROOT object-property delete --identifier urn:nbn:nl:ui:13-xxx --version 1 deaccessioned
```

!!! note "Values starting with `@`"

    A value that starts with `@` is taken literally: `@details.txt` sets the value to the string `@details.txt`, it does not read the file. Use
    `--from-file` to read a value from a file. (The `data-vault` command does not support picocli argument files.)

[object-version-properties]: https://dans-knaw.github.io/dans-ocfl-extensions/object-version-properties/object-version-properties/
