# Multiple modules

Apply the plugin in each module that declares a database. Keep the database
and its model definitions together so `dbflowGenerate` can process them in
one pass.

Expose a factory that calls `createDB` from the defining module. Pass the
resulting database to consumers. Each factory registers its own adapters.
Use distinct table classes for different databases.

See [generated sources](../including-in-project.md#generated-sources) for
source set and dependency requirements.
