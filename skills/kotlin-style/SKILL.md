---
name: kotlin-style
description: Kotlin language code style for any Kotlin project (Android, KMM, CMP, backend, libraries). MUST be loaded before writing, editing or reviewing any Kotlin code (.kt, .kts) — new files, refactors, fixes, generated snippets. Covers line length, parameter order, blank lines, naming, property exposure, functional style, coroutines, Flow usage, errors, time (Duration / kotlinx-datetime) and declaration order.
---

# Kotlin code style

Apply to every line of Kotlin you write or touch. Untouched code in a file is not reformatted unless asked.
Code must read as written by a careful senior engineer: no filler comments, no KDoc on obvious things, no clever one-liners.

## 1. Line length — 110 characters

A line that reaches 110+ characters is split by meaning, not by the formatter.

Extract a long condition or formula into a named local value:

```kotlin
// bad
if (order.status == OrderStatus.Paid && order.items.isNotEmpty() && order.shippingAddress != null && !order.isArchived) {

// good
val readyToShip = order.status == OrderStatus.Paid && order.items.isNotEmpty()
val canBeDelivered = order.shippingAddress != null && !order.isArchived

if (readyToShip && canBeDelivered) {
```

```kotlin
// bad
val total = items.sumOf { it.price * it.quantity } * (1 - discount.percent / 100.0) + shipping.cost - giftCard.balance

// good
val subtotal = items.sumOf { it.price * it.quantity }
val discounted = subtotal * (1 - discount.percent / 100.0)
val total = discounted + shipping.cost - giftCard.balance
```

A signature that does not fit puts every parameter on its own line, trailing comma included:

```kotlin
fun createInvoice(
    customer: Customer,
    items: List<LineItem>,
    dueDate: LocalDate,
    currency: Currency = Currency.Default,
): Invoice {
```

## 2. Parameter order

Independent parameters come first, parameters that depend on or refine them come after.
Object types (the thing being worked on) lead; primitives and options that tune the operation follow; defaults go last.

```kotlin
fun transfer(from: Account, to: Account, amount: Money, note: String? = null)

fun getAllBookingsBetween(start: LocalDate, end: LocalDate)

fun resize(image: Image, width: Int, height: Int = width)
```

### Compose

`modifier` is always the first parameter. The rest go in descending importance:
state/data → event callbacks → optional configuration → content slot (last, so the trailing lambda works).
A composable with 3+ parameters has every parameter on its own line.

```kotlin
@Composable
fun ProductCard(
    modifier: Modifier = Modifier,
    product: Product,
    onClick: () -> Unit,
    onFavoriteToggle: (Boolean) -> Unit,
    highlighted: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
) {
```

Plain Kotlin functions break parameters onto separate lines only when the signature exceeds 110 characters.

## 3. Blank lines between logical blocks

One empty line separates logical blocks. Never two.

In a composable of any real length, every UI component call is its own block:

```kotlin
Column(modifier = modifier.padding(16.dp)) {
    Text(text = profile.name, style = MaterialTheme.typography.titleLarge)

    Spacer(modifier = Modifier.height(8.dp))

    AvatarRow(avatars = profile.friends, onAvatarClick = onFriendClick)

    PrimaryButton(text = "Follow", onClick = onFollow)
}
```

In plain code, group statements that do one thing and separate groups. An `if`/`when`/loop block is usually followed by an empty line:

```kotlin
val user = userRepository.getUserBy(userId) ?: return

val since = clock.now() - 30.days
val orders = orderRepository.getAllOrdersBetween(since, clock.now())

when {
    orders.isEmpty() -> analytics.track(Event.InactiveUser)
    orders.size > 10 -> loyalty.upgrade(user)
}

notifier.sendDigest(user, orders)
```

## 4. Naming lookups

Lookup functions read as a sentence: `<verb><All?><Entity><Preposition>(<argument>)`.

- `get` — direct retrieval by a key; `find` — search or filter that may come back empty.
- `All` when a collection is returned.
- The preposition states how the argument narrows the result: `By` (key, id), `From` (source, container), `Between` (range), `For` (owner, purpose), `In` (scope), `Before` / `After` (time).

```kotlin
fun getOrderBy(orderId: OrderId): Order
fun getAllCommentsFor(post: Post): List<Comment>
fun findAllFilesIn(directory: Directory): List<File>
fun findAllTracksFrom(playlist: Playlist): List<Track>
fun getAllPaymentsBetween(start: Instant, end: Instant): List<Payment>
fun findLastLoginBefore(instant: Instant): Login?
```

## 5. Types and naming

- Enum entries are PascalCase: `PaymentStatus.InProgress`, not `IN_PROGRESS`.
- An interface implementation without a meaningful prefix is `<Interface>Impl`: `UserRepository` → `UserRepositoryImpl`. A meaningful prefix wins when there is one: `RemoteUserRepository`, `InMemoryUserRepository`. `I<Name>` interfaces are allowed only when the plain name is taken by the main implementation.
- A fixed set of states that carry data is a `sealed interface`. Use a `sealed class` when it is exported to Swift and the interface form causes problems there.

```kotlin
sealed interface UploadState {
    data object Idle : UploadState
    data class Uploading(val percentage: Int) : UploadState
    data class Done(val url: Url) : UploadState
    data class Failed(val reason: UploadError) : UploadState
}
```

## 6. Functions, properties, arguments

No expression-body functions. Every function has a block body. A function that returns a value declares its return type;
a function that returns nothing does not write `: Unit`.

```kotlin
// bad
fun fullName(user: User) = "${user.firstName} ${user.lastName}"

// good
fun fullNameOf(user: User): String {
    return "${user.firstName} ${user.lastName}"
}
```

Local `val`/`var` inside a function body have no type — inference is enough.
Properties at class, interface or file level always declare their type. `const val` may omit it.

```kotlin
private val retryDelay: Duration = 2.seconds

fun load() {
    val attempts = 3
    val cache = buildMap { put("key", "value") }
}
```

Mutable state is private and exposed through a typed getter that narrows it:

```kotlin
val uiState: StateFlow<ProfileUiState>
    get() = _uiState.asStateFlow()
private val _uiState: MutableStateFlow<ProfileUiState> = MutableStateFlow(ProfileUiState())

val selected: Set<ItemId>
    get() = _selected
private val _selected: MutableSet<ItemId> = mutableSetOf()
```

Named arguments:

- 3+ arguments → one per line, every argument named.
- `true`, `false` and `null` are always named.
- A single number or string argument may stay unnamed in plain code (`UserId("abc")`, `log("started")`); inside composables every literal is named (`Text(text = "Orders")`).
- Two or more literals in one call are always named.
- `copy` always uses names.

```kotlin
// bad
scheduler.schedule(task, 30.minutes, true)
state.copy(true, null)

// good
scheduler.schedule(
    task = task,
    delay = 30.minutes,
    repeat = true,
)
state.copy(loading = true, error = null)
```

## 7. Collections, functional style, async

Do not instantiate `HashMap`, `HashSet`, `ArrayList` without a concrete reason. Build with `buildList`, `buildMap`, `buildSet` or transform with operators.

```kotlin
val tagsByPost = buildMap {
    posts.forEach { post -> put(post.id, post.tags) }
}

val activeEmails = users
    .filter { it.isActive }
    .map { it.email }
```

Prefer a functional style: `map`, `flatMap`, `filter`, `fold`, `reduce`, `count`, `groupBy`, `associate`, sequences for long chains, `tailrec` where recursion reads better than a loop, currying where it removes repetition, reactive chains instead of callbacks.

```kotlin
val totalByCategory = expenses
    .groupBy { it.category }
    .mapValues { (_, items) -> items.fold(Money.Zero) { sum, item -> sum + item.amount } }

tailrec fun rootOf(node: TreeNode): TreeNode {
    val parent = node.parent ?: return node

    return rootOf(parent)
}
```

A long-running operation that reports progress, completion and errors returns its own state type instead of taking callbacks
(errors in such a stream follow section 8).

```kotlin
fun download(url: Url): Flow<DownloadState> {
    return flow {
        emit(DownloadState.Started)
        // ...
        emit(DownloadState.InProgress(percentage = 40))
        // ...
        emit(DownloadState.Completed(file))
    }
}
```

Callback-based I/O (network, files, database, platform SDKs) is wrapped into coroutines.
One result → `suspendCancellableCoroutine`; a stream → `callbackFlow` with `awaitClose`.
Always handle cancellation: stop the underlying work and clean up partial results.

```kotlin
suspend fun FileStore.write(name: String, bytes: ByteArray): StoredFile {
    return suspendCancellableCoroutine { continuation ->
        val task = startWrite(
            name = name,
            bytes = bytes,
            onDone = { file -> continuation.resume(file) },
            onError = { error -> continuation.resumeWithException(error) },
        )

        continuation.invokeOnCancellation {
            task.cancel()
            delete(name)
        }
    }
}

fun LocationClient.updates(): Flow<Location> {
    return callbackFlow {
        val subscription = subscribe { location -> trySend(location) }

        awaitClose { subscription.cancel() }
    }
}
```

`@Throws` goes on throwing public functions of an SDK or library that other projects consume (Swift/Java interop needs it).
Application code inside a KMM / CMP app does not use it.

Data classes are immutable: `val` properties, read-only collections, changes through `copy` with named arguments.
A mutable data class only after the user approves it for a concrete case.

`Flow` only for data that really changes over time: user edits, sockets, database observation, system events.
A one-shot API response or static/mock data is a `suspend fun` returning the value.

```kotlin
interface CountryRepository {
    suspend fun getAllCountries(): List<Country>
}

interface ShoppingListRepository {
    val items: Flow<List<ShoppingItem>>
    suspend fun add(item: ShoppingItem)
}
```

## 8. Errors

A failure is an exception. A result type (`Result`, a sealed outcome) only when the failure is a normal outcome of the
flow — for example, processing a batch where each item may fail and the rest must go on.

```kotlin
sealed class OrderException(message: String) : Exception(message) {
    class NotFound(val id: OrderId) : OrderException(message = "Order $id not found")
    class AlreadyPaid(val id: OrderId) : OrderException(message = "Order $id is already paid")
}

sealed interface UploadOutcome {
    data class Uploaded(val file: FileRef, val url: Url) : UploadOutcome
    data class Failed(val file: FileRef, val reason: Throwable) : UploadOutcome
}

suspend fun uploadAll(files: List<FileRef>): List<UploadOutcome> {
    return files.map { file ->
        runCatchingSafe { uploader.upload(file) }.fold(
            onSuccess = { url -> UploadOutcome.Uploaded(file = file, url = url) },
            onFailure = { error -> UploadOutcome.Failed(file = file, reason = error) },
        )
    }
}
```

- Own exceptions are a sealed hierarchy with the data needed to handle them; otherwise standard ones
  (`IllegalArgumentException`, `IllegalStateException`) through `require` / `check` / `error`.
- An exception is caught only where it can be handled or translated; translation happens at a boundary, the rest propagates.
- In coroutines never use `runCatching`, `mapCatching`, `recoverCatching` or `catch (e: Throwable)` — they swallow
  `CancellationException`.
  Use `runCatchingSafe`, which rethrows it:

```kotlin
inline fun <T, R> T.runCatchingSafe(block: T.() -> R): Result<R> {
    return try {
        Result.success(block())
    } catch (error: Throwable) {
        if (error is CancellationException) {
            throw error
        }

        Result.failure(error)
    }
}
```

## 9. Time

Time spans are `kotlin.time.Duration`, points in time are kotlinx-datetime types. No raw numbers of milliseconds or
seconds anywhere: not in calls, not in properties, not in parameters.

```kotlin
// bad
delay(5_000)
withTimeout(30_000L) { load() }
val retryDelayMillis: Long = 2_000
val now = System.currentTimeMillis()

// good
delay(5.seconds)
withTimeout(30.seconds) { load() }
val retryDelay: Duration = 2.seconds
val now = Clock.System.now()
val expiresAt = now + 15.minutes
val elapsed = TimeSource.Monotonic.markNow().elapsedNow()
```

- Durations are built with `.milliseconds`, `.seconds`, `.minutes`, `.hours`, `.days` and combined with arithmetic.
- A constant time span is a typed `Duration` property, not a `const val` number.
- Models carry `Instant`, `LocalDate`, `LocalDateTime`, `Duration`, never epoch numbers. A number from an API or a
  platform SDK is converted at the boundary (`Instant.fromEpochMilliseconds(value)`, `value.milliseconds`).
- Elapsed time is measured with `TimeSource.Monotonic`, not by subtracting wall-clock instants.

## 10. Declaration order

Inside a class, interface, object or file:

1. Public properties — each followed directly by its private backing property.
2. Other private properties.
3. `init` blocks.
4. Public `override` functions.
5. Other public functions.
6. `protected` functions.
7. `private` functions.
8. Private inner / nested classes.
9. `companion object` — always last.

```kotlin
class CheckoutViewModel(
    private val cart: CartRepository,
    private val payments: PaymentGateway,
) : ViewModel() {

    val uiState: StateFlow<CheckoutUiState>
        get() = _uiState.asStateFlow()
    private val _uiState: MutableStateFlow<CheckoutUiState> = MutableStateFlow(CheckoutUiState())

    val canPay: StateFlow<Boolean> = combine(
        flow = cart.items,
        flow2 = payments.isAvailable,
    ) { items, available -> items.isNotEmpty() && available }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeout = 5.seconds),
            initialValue = false,
        )

    private var paymentJob: Job? = null

    override fun onCleared() {
        paymentJob?.cancel()
    }

    fun pay() {
        paymentJob = viewModelScope.launch { charge() }
    }

    private suspend fun charge() {
        // ...
    }

    private inner class PaymentListener : PaymentGateway.Listener {
        override fun onAuthorized(receipt: Receipt) { /* ... */ }
        override fun onDeclined(reason: DeclineReason) { /* ... */ }
    }

    companion object {
        private const val MAX_RETRIES = 3
    }
}
```

### Multi-method callbacks

Never inline a large `object : Listener { override ...; override ... }` at the call site.

- Many call sites need the same kind of callback → a small DSL:

```kotlin
player.listen {
    onStarted { showControls() }
    onFinished { next() }
}
```

- A single place with more than 1–2 lines per method → a `private inner class` after all private functions (before `companion object`), passed as an instance or held in a property:

```kotlin
private val paymentListener: PaymentGateway.Listener = PaymentListener()

fun start() {
    payments.register(paymentListener)
}
```

## Automated checks

In projects scaffolded with the `mobile-development` skill, detekt's `kotlin-style` rule set checks block bodies, property
types, `get()` exposure, named arguments and `copy`, composable `modifier` position and parameter wrapping,
forbidden calls and numbers used as time spans. Run `./gradlew detekt`; everything else on this list is checked by reading.

## Checklist before finishing

- [ ] No line at 110+ characters; long conditions and formulas extracted into named values.
- [ ] Parameters ordered independent → dependent; Compose: `modifier` first, 3+ params one per line.
- [ ] One blank line between logical blocks; each UI call in a long composable separated.
- [ ] Lookups named `get/find` + `All?` + entity + preposition.
- [ ] Enum entries PascalCase; `Impl` only without a better prefix; data-carrying states are sealed.
- [ ] No expression-body functions; return types explicit; class-level properties typed, locals untyped.
- [ ] Mutable state private, exposed via `get()`; literals and `copy` arguments named.
- [ ] Builders and operators instead of `ArrayList`/`HashMap`; callbacks wrapped in coroutines with cancellation cleanup.
- [ ] `Flow` only for data that changes; data classes immutable; `@Throws` only in SDK/library code.
- [ ] Failures are exceptions; result types only for expected outcomes; `runCatchingSafe` in coroutines.
- [ ] Time through `Duration` and kotlinx-datetime; no millisecond or second numbers.
- [ ] Declaration order: public props → private props → overrides → public → protected → private → inner classes → companion.
