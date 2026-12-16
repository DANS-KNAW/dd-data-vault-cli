dd-data-vault-cli
=================

Command line tool to interact with the `dd-data-vault` service.

SYNOPSIS
--------

```bash
# Import
data-vault -r <storageRoot> import start [ -s | --single-object ] <path>
data-vault -r <storageRoot> import status { <id> | -a | --all }
data-vault -r <storageRoot> import list [ --pending ] [ --running ] \
    [ --success ] [ --failed ] [ { -l | --limit } <n> \
    [ { -o | --offset } <n> ] ] [ --short ]
data-vault -r <storageRoot> import find-by-batch <batch> [ --pending ] \
    [ --running ] [ --success ] [ --failed ] [ { -l | --limit } <n> \
    [ { -o | --offset } <n> ] ] [ --short ]
data-vault -r <storageRoot> import restage-failed <selector>
data-vault -r <storageRoot> import cleanup

# Layers
data-vault -r <storageRoot> layer new [ --yes ]
data-vault -r <storageRoot> layer list-ids [ --open ] [ --closed ] \
    [ --archived ] [ --for-object <object-id> ] [ --top | --exclude-top ]
data-vault -r <storageRoot> layer status { <ID> | top }
data-vault -r <storageRoot> layer top
data-vault -r <storageRoot> layer archive <ID>
data-vault -r <storageRoot> layer reopen \
    { <ID> | --for-object <object-id> [ --leave-unblocked ] }
data-vault -r <storageRoot> layer close <ID>
data-vault -r <storageRoot> layer rearchive <ID>
data-vault -r <storageRoot> layer delete-empty [ --yes ] <ID>

# Item store
data-vault -r <storageRoot> itemstore create-directory <path>
data-vault -r <storageRoot> itemstore delete-directory <path>
data-vault -r <storageRoot> itemstore delete-file <path>
data-vault -r <storageRoot> itemstore copy-directory-into <source> <destination>
data-vault -r <storageRoot> itemstore copy-file-into <source> <destination>
data-vault -r <storageRoot> itemstore copy-file-out-of <source> <destination>

# Copy batch
data-vault -r <storageRoot> copy-batch <source> <target>

# Consistency check
data-vault -r <storageRoot> consistency-check new \
    { { -l | --layer } <ID> | -a | --check-layer-ids }
data-vault -r <storageRoot> consistency-check get <ID>

# OCFL objects
data-vault -r <storageRoot> ocfl list-objects [ --blocked | --unblocked ] \
    [ --ingested | --uningested ] [ { -l | --limit } <n> ] \
    [ { -o | --offset } <n> ]
data-vault -r <storageRoot> ocfl describe-object <object-id>
data-vault -r <storageRoot> ocfl describe-version <object-id> \
    [ <version> | latest ]
data-vault -r <storageRoot> ocfl list-files <object-id> [ <version> | latest ]
data-vault -r <storageRoot> ocfl list-extension-files <object-id>
data-vault -r <storageRoot> ocfl get-extension-file <object-id> <path> \
    { <destination> | - }
data-vault -r <storageRoot> ocfl block-object [ <object-id> | - ]
data-vault -r <storageRoot> ocfl is-object-blocked [ <object-id> | - ]
data-vault -r <storageRoot> ocfl clear-object-block [ <object-id> | - ]
data-vault -r <storageRoot> ocfl purge-object <object-id> --reason <text> \
    [ --yes ] [ --wait ]
data-vault -r <storageRoot> ocfl purge-status <object-id> [ --all ]
data-vault -r <storageRoot> ocfl export [ --up-to-layer <ID> ] \
    { <object-id>... | --from-file { <file> | - } | --all }
data-vault -r <storageRoot> ocfl export list [ --full ]
data-vault -r <storageRoot> ocfl export status <job-id>
data-vault -r <storageRoot> ocfl export cancel <job-id>
data-vault -r <storageRoot> ocfl export delete <job-id>

# Object version properties
data-vault -r <storageRoot> object-property get { --identifier | -i } <id> \
    [ { --version | -v } <version> ] [ <property-name> ]
data-vault -r <storageRoot> object-property set { --identifier | -i } <id> \
    { --version | -v } <version> <property-name> \
    { <value> | --from-file <file> } [ --json ]
data-vault -r <storageRoot> object-property set { --input-file | -f } \
    <csv-file> [ --json ]
data-vault -r <storageRoot> object-property delete { --identifier | -i } <id> \
    { --version | -v } <version> <property-name>
```

For more information on a subcommand use:

```bash
data-vault <subcommand> --help
```

### Command line completion

`data-vault generate-completion` prints a bash completion script for the CLI. Besides the commands and options, it completes the value of `-r`/
`--storage-root` with the names of the storage roots in the configuration file of the user who runs it. These names are fixed in the script, so after
adding or removing a storage root, generate and install the script again, e.g.:

```bash
data-vault generate-completion > /etc/bash_completion.d/data-vault-completion.sh
```

`data-vault --help` also lists the configured storage roots.

### Wait if unavailable

While the service cannot reach the remote archive (a moratorium on network actions towards the archive, to avoid triggering its hammer protection), requests
that need the archive are answered with `503 Service Unavailable` and a `Retry-After` header. By default, the CLI then fails at once. With `-w`/
`--wait-if-unavailable` it waits as long as the service asks and retries once; with a value, e.g. `-w 20m`, it waits at most that
long and fails at once if the service asks for a longer wait:

```bash
data-vault -r <storageRoot> -w layer status <ID>
data-vault -r <storageRoot> --wait-if-unavailable=20m layer list-ids
```

The option must come before the subcommand. It only has an effect on commands that send a GET request, i.e., commands that read information, except
`itemstore copy-file-out-of`. For other commands, such as `layer reopen`, it is ignored: they always fail at once, because the service may already have
processed part of the request. `layer reopen --for-object` sends both: with `-w` its GET requests wait, its reopen requests do not.

### Rearchiving reopened layers

A reopened layer must be closed and archived again explicitly: wait until `layer status <ID>` reports that it is `OPEN`, and when the changes have been
made, use `layer close <ID>` and then `layer rearchive <ID>`, which overwrites the existing archive. (`layer archive` refuses to overwrite an archive.) The top
layer cannot be closed, archived or rearchived: it is closed and archived when a new top layer is created with `layer new`. To archive everything, for
example when a storage root is handed over to another organization, see
[Closing off a storage root](https://dans-knaw.github.io/dd-data-vault/closing-off/){:target=_blank} in the documentation of the service.

### Creating a new top layer

`layer new` closes the current top layer, creates a new, empty top layer and schedules the old one for archiving. The archive of a layer whose content is
smaller than the minimal archive size of the service is padded to that size, so creating new layers often can take up much more space in the archive than
the content itself. Therefore, the command asks for confirmation (`--yes` skips this).

### Deleting empty layers

A layer that contains no items anymore, for example because a purge removed the only object in it, cannot be archived or rearchived: its archive would
have no content. Delete it with `layer delete-empty <ID>` instead, while it is `OPEN` or `CLOSED`. This deletes its archive, its staging directory and its
records, and cannot be undone, so the command asks you to type the layer ID to confirm (`--yes` skips this). The top layer, an `ARCHIVED` layer and a
layer with items cannot be deleted. If the deletion is interrupted, run the command again. For the same reason, `layer new` is refused while the top
layer is empty.

### Exporting OCFL objects

`ocfl export` writes an OCFL storage root with the requested objects (or all objects, with `--all`) to the export directory of the service, so that it
can be validated by an independent tool, such as `rocfl validate`. Exporting must be enabled in the configuration of the service. The command
creates an export job and prints it, with the path of the storage root on the server; follow the job with `ocfl export status <job-id>`. The job recalls archives from tape if needed, so it can take hours or days. When it is `DONE`, validate the storage root
on the server, and then remove it with `ocfl export delete <job-id>`. See
[Exporting objects for validation](https://dans-knaw.github.io/dd-data-vault/export/){:target=_blank} in the documentation of the service for the
details: the phases of the job, the disk space it needs and what the warnings mean.

The export shows the objects as they were up to and including one layer: newer layers are ignored. By default this is the newest layer below the top
layer, so that the export only contains archived content. To include the latest changes, first create a new top layer with `layer new` and wait until
the previous top layer is `ARCHIVED` (`layer status <ID>`). To export an older state, pass `--up-to-layer <ID>`. Layer IDs are the times at which the
layers were created, in milliseconds since the epoch, so the layer that was current at a given moment is the newest layer whose ID is below that moment:

```bash
data-vault -r <storageRoot> layer list-ids --archived
date -d '2026-12-01 00:00' +%s000
```

The job and `ocfl export status` report which requested objects have changes in newer layers, i.e. whose current state is not the exported one.

Only one export job can be unfinished at a time. An export is refused while a reopen job is pending or running, or while a layer up to and including the
chosen layer is not `ARCHIVED`; while the export is unfinished, `layer reopen` is refused. `ocfl export cancel <job-id>` stops a job and deletes its
directory.
