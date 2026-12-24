# Observing queries

Use `toFlow` to run a query when collection starts and again when an observed
table changes. The runtime includes coroutine support.

```kotlin
import com.dbflow5.adapter.toFlow
import com.dbflow5.query.select
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalCoroutinesApi::class)
fun observeUsers(db: AppDatabase): Flow<List<User>> =
    db.userAdapter.select().toFlow(db) { list() }
```

Pass `runQueryOnCollect = false` to wait for the first change. Cancelling
collection removes the observer. Use DBFlow transactions for writes so the
observer receives change notifications.

`Transaction.Builder.toFlow()` runs a single transaction per collection and
then completes. For Android alternatives, see [Android integrations](../android.md).
