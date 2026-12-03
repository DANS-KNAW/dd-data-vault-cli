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

This changes the clear command's former `false` standard output; scripts must use its exit status instead. The service now returns `204` without a body instead of `200` with JSON `false`, so API clients must be updated or regenerated and deployed with the compatible service.

These commands require a service implementing the `2.1.2-SNAPSHOT` API contract; the snapshot API artifact must be available to build the CLI.

### Layers

`data-vault -r ROOT layer list-ids` prints the ids of the layers as a JSON array, in ascending order. `--open`, `--closed` and `--archived` select layers in that state; they can be combined, and a layer is then listed if it is in any of the given states. The state is determined without contacting the remote archive. `--for-object ID` selects the layers that contain anything of the OCFL object `ID`; combined with state options, both conditions apply. For example, `layer list-ids --for-object ID --archived` lists the layers of the object that would still have to be recalled from tape.

`data-vault -r ROOT layer top` prints the id of the top layer, and nothing else, for use in scripts. `layer status top` prints its complete status.

### Reopening the layers of an object

Purging an object from the vault starts by reopening every layer that contains anything of it. `data-vault -r ROOT layer reopen --for-object ID`:

1. blocks the object, so that no new versions of it are imported until the purge (with `--leave-unblocked`, it does not; the object must then be blocked with `ocfl block-object` before the purge);
2. finds the layers that contain anything of the object, and requests reopening of each one that is not `OPEN`;
3. prints the layers as a JSON array of layer statuses on standard output, each with its reopen job as `latestJob` if one was requested, and a summary on standard error.

Reopening an archived layer can take hours, because the archive may have to be recalled from tape. Repeat the command to follow the progress: a repeated request returns the unfinished reopen job, so nothing is requested twice. When the summary reports that all layers are `OPEN`, the object can be purged. The object stays blocked until it is purged or the block is cleared with `ocfl clear-object-block` (e.g., when the purge is abandoned). The reopened layers must be closed and archived again afterwards (`layer close ID`, `layer rearchive ID`).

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
