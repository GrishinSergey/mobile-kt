---
name: mobile-development
description: Architecture and project rules for Kotlin Multiplatform (KMM), Compose Multiplatform (CMP) and native Android apps — layers (data/domain/presentation/infrastructure), model naming, MVI ViewModels, Navigation3, DI (Koin / Hilt), networking, local storage, KSP, build-logic and multi-module structure. MUST be loaded before designing, scaffolding, refactoring or reviewing any KMM, CMP or Android code, Gradle module or build script. Not for pure iOS (Swift-only) projects.
---

# Mobile development

Load together with the `kotlin-style` skill. Rules about the Kotlin language — formatting, naming, arguments,
immutability, `Flow`, errors, time, coroutines — live only there. This skill covers what is specific to mobile apps:
where code goes, what layers and models are called, and how the project is built. Every example here follows `kotlin-style`.
Paths such as `assets/detekt/` are relative to this skill's directory.

## Stack

| Concern                 | KMM / CMP                                         | Android only                          |
|-------------------------|---------------------------------------------------|---------------------------------------|
| Networking              | Ktor (Ktorfit only after the KSP check and a trial build) | Retrofit + OkHttp             |
| Serialization           | kotlinx.serialization                             | kotlinx.serialization                 |
| DI                      | Koin (DSL, no annotations)                        | Hilt                                  |
| Navigation              | Navigation3 + Koin `navEntry` / `tabEntry`        | Navigation3 + own entries DSL         |
| User settings           | DataStore                                         | DataStore                             |
| Database                | Room if the KSP check and a trial build pass, else SQLDelight | Room                      |
| Code generation         | KSP only                                          | KSP only                              |
| Build constants         | BuildKonfig (after the compatibility check)       | `BuildConfig`                         |
| Date / time             | kotlinx-datetime                                  | kotlinx-datetime                      |
| Images                  | Coil 3                                            | Coil 3                                |
| Logging                 | Kermit                                            | Kermit                                |
| Strings / resources     | Compose Resources                                 | Compose Resources / Android resources |
| Collections in UI state | kotlinx.collections.immutable                     | kotlinx.collections.immutable         |
| Static analysis         | detekt 2 + ktlint wrapper + compose-rules + own `kotlin-style` rules | same               |

## Non-negotiables

1. Three layers plus support packages: `data`, `domain`, `presentation`, `infrastructure`, `di`.
   Data models (`*Entity`, `Api*`) never leave `data`; domain models never reach composables; UI models never reach `domain`.
2. Repository interfaces live in `domain/contracts`, implementations in `data/repositories` and map data models to domain models.
3. Models of every layer carry primitives, value classes and other models — never `Flow`, `StateFlow`, Compose `State`, `LiveData`, channels or callbacks.
4. Errors are mapped at layer boundaries: data → domain exceptions in repositories, errors → state or effects in ViewModels.
5. No `withContext(Dispatchers.IO)` around Ktor, Retrofit, Room, SQLDelight or DataStore calls — they are main-safe. Switch only for blocking work such as file I/O, inside the repository or data source doing it.
6. Code generation is KSP. Before adding KSP to any module, check its compatibility (see section "Build logic" → KSP check) and report the result to the user. A library that needs kapt or another processor — tell the user immediately, before writing code around it.
7. All DI modules are in the `di` package of their Gradle module. Never scattered into feature packages.
8. Every app takes `applicationId` and version from build parameters: `1.0.0 (1)` locally, CI passes real values.
9. Build configuration lives in `build-logic` convention plugins; module build files keep only plugins, dependencies and module-specific tasks.
10. `gradle/libs.versions.toml` holds every dependency and plugin version. No versions inline in build files.
11. Secrets: `local.properties` locally, GitHub secrets on CI. Never committed.
12. In a multi-module project a feature depends only on `:core`, `:uikit` and other base modules — never on another feature. What it needs from outside is declared in its `contracts` package and implemented by `:app`.
13. detekt only reports (`autoCorrect = false`). Formatting fixes are proposed by the code-review agent, never applied by detekt. Scaffolding copies `assets/detekt/` (config and the `kotlin-style` rule set).

## Contents

- Architecture
- Data and storage
- MVI
- Navigation — Navigation3 + Koin
- Navigation — Navigation3 + Hilt (Android only)
- DI
- Build logic
- Multi-module projects

## Architecture

### Packages (single Gradle module)

```
<root package>/
├── data/
│   ├── api/
│   │   ├── services/      XApiService — HTTP calls, Api* in and out
│   │   └── models/        Api* models
│   ├── database/
│   │   ├── entities/      *Entity, <A>To<B>Links
│   │   └── dao/           *Dao
│   ├── datasources/       XApiDataSource, XDbDataSource, platform data sources (BLE, files)
│   ├── repositories/      XRepositoryImpl
│   └── converters/        XConverters.kt, XDbConverters.kt
├── domain/
│   ├── models/            plain domain models
│   ├── contracts/         repository and service interfaces
│   └── usecases/          XUseCase
├── presentation/
│   ├── <feature>/
│   │   ├── <screen>/      XViewModel (+ contract), XScreen, XContent
│   │   └── uimodels/      Ui* models
│   └── common/            UI models and pieces shared by features
├── infrastructure/        platform services: scheduler, workers, permissions, clipboard
└── di/                    every DI module of this Gradle module
```

The UI kit (theme, components) is a separate package or `:uikit` module, outside `presentation/<feature>`.

### Dependency direction

```
presentation ──► domain ◄── data
      │             ▲
      └──► infrastructure (through domain/contracts or its own interfaces)
```

- `domain` depends on nothing in the app: no Android, no Compose, no Ktor, no Room, no serialization annotations.
- `data` implements `domain/contracts`.
- `presentation` calls use cases. It may take a repository contract from `domain/contracts` directly when a use case would only forward the call — never a `data` class.
- `di` knows everything and wires it.

### Model naming

| Layer        | Pattern                                       | Examples                                     |
|--------------|-----------------------------------------------|----------------------------------------------|
| API          | `Api<Name>` mirroring the API schema name; `Data` suffix when the schema itself is named so | `ApiUser`, `ApiUserData`, `ApiUserStatus`, `ApiCreateOrderRequest` |
| Database     | `<Name>Entity`                                | `UserEntity`, `WorkoutExerciseEntity`        |
| Link table   | `<A>To<B>Links`                               | `UserToGroupLinks`, `TrackToPlaylistLinks`   |
| Domain       | plain name                                    | `User`, `Order`, `PaymentStatus`             |
| UI           | `Ui<Name>`, `Ui<Name>Data` when it mirrors a domain model 1:1 | `UiUser`, `UiOrderSummary`                   |
| Screen state | `<Screen>Contract.State`                      | `ProfileContract.State`                      |

### Mapping

- `Api*` / `*Entity` → domain: extension functions in `data/converters`, called only inside `*RepositoryImpl`.
- Domain → `Ui*`: in the ViewModel or a presentation mapper next to the UI models.
- `Ui*` / user input → domain: in the ViewModel, right before calling the use case or repository contract.
- Names: `toDomain()`, `toEntity()`, `toApiRequest()`, `toUi()`.

```kotlin
fun ApiUser.toDomain(): User {
    return User(
        id = UserId(userId),
        name = fullName,
        email = email,
    )
}

fun User.toUi(): UiUser {
    return UiUser(
        id = id.value,
        title = name,
        subtitle = email.orEmpty(),
    )
}
```

### Models

```kotlin
data class Order(
    val id: OrderId,
    val items: List<OrderItem>,
    val status: OrderStatus,
    val placedAt: Instant,
)

val paid = order.copy(status = OrderStatus.Paid)
```

- Carry primitives, value classes and other models. Never `Flow`, `StateFlow`, `MutableState`, `LiveData`, channels or callbacks.
- Epoch numbers from an API or a database become kotlinx-datetime / `Duration` values in the converters; nothing above `data` sees them.
- Domain models have no framework annotations. `@Serializable` belongs to `Api*`, `@Entity` to entities, `@Immutable` to UI models.

### Errors

The failure model (exceptions, result types for expected outcomes, `runCatchingSafe`) is in `kotlin-style` → Errors.
Here: where each layer handles it.

| Layer        | What happens                                                                                       |
|--------------|----------------------------------------------------------------------------------------------------|
| Data         | Repository catches transport / storage exceptions it can name and rethrows domain exceptions. Everything else propagates. |
| Domain       | Throws standard Kotlin exceptions or its own sealed exceptions.                                     |
| Presentation | `runCatchingSafe { }` and a `when` over the error that turns it into state or an effect.           |

```kotlin
override suspend fun getOrderBy(id: OrderId): Order {
    val response = try {
        apiDataSource.getOrder(id.value)
    } catch (error: ClientRequestException) {
        if (error.response.status == HttpStatusCode.NotFound) {
            throw OrderException.NotFound(id)
        }

        throw error
    }

    return response.toDomain()
}
```

```kotlin
private suspend fun pay(orderId: OrderId) {
    delegate.updateUiState { copy(paying = true) }

    runCatchingSafe { payOrderUseCase(orderId) }
        .onSuccess { delegate.updateUiState { copy(paying = false, paid = true) } }
        .onFailure { error ->
            delegate.updateUiState { copy(paying = false) }

            when (error) {
                is OrderException.AlreadyPaid -> delegate.updateUiState { copy(paid = true) }
                else -> delegate.emitSideEffect(Effect.ShowError(message = error.message.orEmpty()))
            }
        }
}
```

### Threading

- Ktor, Retrofit, Room, SQLDelight (with coroutines extensions) and DataStore are main-safe. Call them directly.
- Blocking work (files, heavy parsing, legacy blocking SDKs) switches with `withContext(Dispatchers.IO)` where it happens — in the repository or data source, not in the ViewModel.
- Dispatchers are not injected unless the project decides otherwise.

### Infrastructure

`infrastructure` holds platform services the app uses but which are not a data source:
scheduling, background workers, permissions, clipboard, haptics, notifications.
BLE devices, files and other sources of data belong to `data/datasources`.

The contract is an interface in common code; implementations live in `androidMain` / `iosMain`.
Construction goes through an `expect` factory on the companion, so common code can build it when the platform needs no extra input:

```kotlin
interface Clipboard {
    fun copy(text: String)

    companion object
}

expect fun Clipboard.Companion.create(platform: PlatformContext): Clipboard
```

```kotlin
// androidMain
actual fun Clipboard.Companion.create(platform: PlatformContext): Clipboard {
    return AndroidClipboard(manager = platform.context.getSystemService(ClipboardManager::class.java))
}

// iosMain
actual fun Clipboard.Companion.create(platform: PlatformContext): Clipboard {
    return IosClipboard(pasteboard = UIPasteboard.generalPasteboard)
}
```

When construction needs more than one platform object, use a platform builder class instead and register its result in a platform DI module (section "DI").

### Testing

Test what is critical, not everything. What is critical is agreed with the user per project.
Always covered: database migrations (section "Data and storage").

## Data and storage

### Chain

```
XRepositoryImpl                — implements domain/contracts, owns cache policy, applies converters
    ├── XApiDataSource → XApiService → HTTP      (Api* models)
    ├── XDbDataSource / XDao                     (*Entity)
    └── platform data sources (BLE, files)       (their own models)
```

### API models

```kotlin
@Serializable
data class ApiUser(
    val userId: String,
    val fullName: String,
    val email: String? = null,
    val status: ApiUserStatus? = null,
)

@Serializable
enum class ApiUserStatus { Active, Blocked }
```

- `Api<Name>` mirrors the schema name; add `Data` only when the schema is named so.
- Response fields that the API may omit are nullable with `= null`. Required request fields are non-null.
- Enums are `@Serializable enum class`, not `String`.
- One `Json` instance for the whole app, registered in DI.
- Dates through kotlinx-datetime types and contextual serializers registered on that `Json`.

### API services

KMM / CMP — Ktor. One service per backend area. No try/catch, no logic, `Api*` in and out.

```kotlin
class OrdersApiService(private val client: HttpClient) {

    suspend fun getOrder(orderId: String): ApiOrder {
        return client.get("orders/$orderId").body()
    }

    suspend fun createOrder(request: ApiCreateOrderRequest): ApiOrder {
        return client.post("orders") { setBody(request) }.body()
    }
}
```

Ktorfit is allowed only when the KSP check passes for the module (section "Build logic").

Android only — Retrofit + OkHttp with the kotlinx.serialization converter:

```kotlin
interface OrdersApiService {

    @GET("orders/{orderId}")
    suspend fun getOrder(@Path("orderId") orderId: String): ApiOrder

    @POST("orders")
    suspend fun createOrder(@Body request: ApiCreateOrderRequest): ApiOrder
}
```

Query parameters with dates: convert explicitly (`Instant.toString()`), contextual serializers do not apply to them.

### Data sources

- One data source per storage medium, not per screen. Returns its own models, knows nothing about the domain.
- `XApiDataSource` always exists, even as a pass-through: it is the seam for replacing the source later.
- `XDbDataSource` only when an operation spans several DAOs, decides between sources inside the DB, or composes several reads. Otherwise the repository uses the DAO directly.
- Transactions live in the DB data source or the DAO, never in the repository.

### Repositories

```kotlin
class OrdersRepositoryImpl(
    private val apiDataSource: OrdersApiDataSource,
    private val orderDao: OrderDao,
) : OrdersRepository {

    override val orders: Flow<List<Order>>
        get() = orderDao.observeAll().map { rows -> rows.map { row -> row.toDomain() } }

    override suspend fun refresh() {
        val orders = apiDataSource.getAllOrders()

        orderDao.replaceAll(orders.map { order -> order.toEntity() })
    }
}
```

- Only domain models cross the boundary.
- Converters are called here.
- Cache policy (what is stale, when to fetch, what to emit) is decided here.
- Observed tables and settings are exposed as `Flow`, API calls as `suspend fun` (the rule is in `kotlin-style`).
- Error mapping to domain exceptions happens here (section "Architecture" → Errors).

### Converters

- `<Feature>Converters.kt` — `Api*` ↔ domain. `<Feature>DbConverters.kt` — `Api*` → entity, entity → domain. Separate files.
- Cached domain: `Api → Entity` and `Entity → Domain` only; reads always come from the database. Uncached domain: `Api → Domain` only.
- When a domain becomes cached, its `Api*.toDomain()` is deleted, not kept.

### User settings — DataStore

Settings are a typed `@Serializable` data class in a DataStore file, exposed through a repository contract.

```kotlin
@Serializable
data class SettingsData(
    val themeMode: ThemeMode = ThemeMode.System,
    val languageTag: String? = null,
)

class SettingsRepositoryImpl(private val store: DataStore<SettingsData>) : SettingsRepository {

    override val settings: Flow<Settings>
        get() = store.data.map { data -> data.toDomain() }

    override suspend fun update(transform: (Settings) -> Settings) {
        store.updateData { data -> transform(data.toDomain()).toData() }
    }
}
```

The store is created per platform (file path differs) in a platform DI module:

```kotlin
// commonMain
expect val settingsStoreModule: Module

// iosMain
actual val settingsStoreModule: Module = module {
    single<DataStore<SettingsData>> {
        DataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = SettingsDataSerializer,
                producePath = { documentsPath(fileName = "settings.json") },
            ),
        )
    }
}
```

Sensitive values (tokens) go to a separate encrypted store, never into the settings file.

### Database — Room or SQLDelight

Before setting up a database in a project:

1. Run the KSP check (section "Build logic") for the module that will host the database.
2. Do a trial build: add Room with its per-target processors (`kspAndroid`, `kspIosArm64`, `kspIosSimulatorArm64`)
   and one entity + DAO, then build Android and one iOS target.
3. Tell the user the result and the choice:
   - the trial build passes → **Room** (KMP Room for KMM / CMP, regular Room for Android only);
   - it fails because of KSP on that module → **SQLDelight**, with the failing task and the issue link.
4. Say how hard the integration is in this project (existing modules, plugins, AGP / Kotlin versions).

#### Entities

```kotlin
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String?,
)

@Entity(
    tableName = "user_to_group_links",
    primaryKeys = ["userId", "groupId"],
)
data class UserToGroupLinks(
    val userId: String,
    val groupId: String,
)
```

- A regular table: `<Name>Entity`.
- A many-to-many link table: `<A>To<B>Links` (still annotated `@Entity` in Room).
- When the framework builds the relation (Room `@Relation` + `@Junction`), use it instead of hand-written joins.
- DAOs: `<Name>Dao`. Multi-step writes within one DAO are a `@Transaction` method on the DAO.

#### Migrations

Migrations are always written and always tested.

- Room: `room { schemaDirectory("$projectDir/schemas") }`, schemas committed, `AutoMigration` where possible, manual `Migration` otherwise, tests with `MigrationTestHelper` for every version step.
- SQLDelight: `.sqm` migration files, `verifyMigrations = true`, and a test that runs every migration on a real driver and checks the resulting schema and data.

## MVI

Every screen has one ViewModel with three types:

| Type     | What it is                                         | Example                                     |
|----------|----------------------------------------------------|---------------------------------------------|
| `State`  | Immutable snapshot of everything the UI renders    | loading flag, list content, field values    |
| `Event`  | User actions sent from UI to ViewModel             | `Refresh`, `ItemClicked(id)`                |
| `Effect` | One-shot actions that must not replay on recomposition | navigate, show a snackbar, close keyboard |

### Base

`utils/mvi/` (or `:core`) holds the public contract and the private delegate.
The contract the UI sees is only `state`, `effect` and `event()`; updating state and emitting effects stay inside the ViewModel.

```kotlin
interface UnidirectionalViewModel<STATE, EVENT, EFFECT> {
    val state: StateFlow<STATE>
    val effect: Flow<EFFECT>

    fun event(event: EVENT)
}
```

```kotlin
class MviDelegate<STATE, EFFECT> internal constructor(initialState: STATE) {

    val state: StateFlow<STATE>
        get() = _state.asStateFlow()
    private val _state: MutableStateFlow<STATE> = MutableStateFlow(initialState)

    val effect: Flow<EFFECT>
        get() = _effect.receiveAsFlow()
    private val _effect: Channel<EFFECT> = Channel(capacity = Channel.BUFFERED)

    fun updateUiState(block: STATE.() -> STATE) {
        _state.update(block)
    }

    suspend fun emitSideEffect(effect: EFFECT) {
        _effect.send(effect)
    }
}

fun <STATE, EFFECT> mvi(initialState: STATE): MviDelegate<STATE, EFFECT> {
    return MviDelegate(initialState)
}
```

```kotlin
@Composable
fun <STATE, EVENT, EFFECT> use(
    viewModel: UnidirectionalViewModel<STATE, EVENT, EFFECT>,
): StateDispatchEffect<STATE, EVENT, EFFECT> {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dispatch = remember(viewModel) { OnDispatchEvent<EVENT> { event -> viewModel.event(event) } }

    return StateDispatchEffect(
        state = state,
        dispatch = dispatch,
        effectFlow = viewModel.effect,
    )
}

@Immutable
data class StateDispatchEffect<STATE, EVENT, EFFECT>(
    val state: STATE,
    val dispatch: OnDispatchEvent<EVENT>,
    val effectFlow: Flow<EFFECT>,
)

fun interface OnDispatchEvent<EVENT> {
    operator fun invoke(event: EVENT)
}
```

`collectInLaunchedEffect` collects effects with `repeatOnLifecycle(STARTED)` on `Dispatchers.Main.immediate`
(reference: fitspot-kmm `utils/mvi/utils.kt`).

### Contract

In the ViewModel file, as an interface named `<Screen>Contract`:

```kotlin
interface ProfileContract {

    @Immutable
    data class State(
        val loading: Boolean = true,
        val profile: UiProfile? = null,
        val posts: ImmutableList<UiPost> = persistentListOf(),
    )

    @Immutable
    sealed interface Event {
        data object Refresh : Event
        data class PostClicked(val postId: String) : Event
    }

    @Immutable
    sealed interface Effect {
        data object NavigateBack : Effect
        data class OpenPost(val postId: String) : Effect
        data class ShowError(val message: String) : Effect
    }
}
```

### ViewModel

```kotlin
class ProfileViewModel(
    private val getProfileUseCase: GetProfileUseCase,
    private val getAllPostsByUseCase: GetAllPostsByUseCase,
    savedStateHandle: SavedStateHandle,
) : ViewModel(), UnidirectionalViewModel<State, Event, Effect> {

    override val state: StateFlow<State>
        get() = delegate.state
    override val effect: Flow<Effect>
        get() = delegate.effect

    private val delegate: MviDelegate<State, Effect> = mvi(initialState = State())
    private var selectedPostId: String? by savedStateHandle.value(default = null)

    init {
        viewModelScope.launch { load() }
    }

    override fun event(event: Event) {
        when (event) {
            Event.Refresh -> viewModelScope.launch { load() }
            is Event.PostClicked -> viewModelScope.launch { openPost(event.postId) }
        }
    }

    private suspend fun load() {
        delegate.updateUiState { copy(loading = true) }

        runCatchingSafe {
            val profile = getProfileUseCase()
            val posts = getAllPostsByUseCase(profile.id)

            delegate.updateUiState {
                copy(
                    loading = false,
                    profile = profile.toUi(),
                    posts = posts.map { post -> post.toUi() }.toImmutableList(),
                )
            }
        }
            .onFailure { error ->
                delegate.updateUiState { copy(loading = false) }
                delegate.emitSideEffect(Effect.ShowError(message = error.message.orEmpty()))
            }
    }

    private suspend fun openPost(postId: String) {
        selectedPostId = postId

        delegate.emitSideEffect(Effect.OpenPost(postId = postId))
    }
}
```

Rules:

- The delegate is private. Only the ViewModel updates state and emits effects.
- Domain models are mapped to `Ui*` here (or by a presentation mapper called here). `State` holds only `Ui*` models and primitives.
- Every coroutine failure path goes through `runCatchingSafe`; errors become state or an effect via `when` (section "Architecture" → Errors).
- The ViewModel never receives a navigator. Navigation is an `Effect` handled by the screen.

### Screen and content

```
presentation/profile/
├── ProfileViewModel.kt     ViewModel + ProfileContract
├── ProfileScreen.kt        takes the ViewModel, handles effects, calls the content
├── ProfileContent.kt       stateless, state + callbacks only, has previews
└── uimodels/UiProfile.kt
```

```kotlin
@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel,
    onOpenPost: (String) -> Unit,
    onBack: () -> Unit,
) {
    val (state, dispatch, effects) = use(viewModel)

    effects.collectInLaunchedEffect { effect ->
        when (effect) {
            Effect.NavigateBack -> onBack()
            is Effect.OpenPost -> onOpenPost(effect.postId)
            is Effect.ShowError -> showError(effect.message)
        }
    }

    ProfileContent(
        modifier = modifier,
        state = state,
        onRefresh = { dispatch(Event.Refresh) },
        onPostClick = { postId -> dispatch(Event.PostClicked(postId = postId)) },
    )
}
```

- Composables below the screen receive state pieces and callbacks, never the ViewModel.
- Pass children only what they need, not the whole `State`.

### SavedStateHandle

Two delegates; the property name is the key.

```kotlin
private val query: MutableStateFlow<String> by savedStateHandle.saved(default = "")
private var selectedTab: Tab by savedStateHandle.value(default = Tab.All)
```

```kotlin
typealias SavedFlow<T> = PropertyDelegateProvider<Any?, ReadOnlyProperty<Any?, MutableStateFlow<T>>>

fun <T> SavedStateHandle.saved(default: T): SavedFlow<T> {
    return PropertyDelegateProvider { _, property ->
        val flow = getMutableStateFlow(key = property.name, initialValue = default)

        ReadOnlyProperty { _, _ -> flow }
    }
}

fun <T> SavedStateHandle.value(default: T): ReadWriteProperty<Any?, T> {
    return SavedValue(handle = this, default = default)
}

private class SavedValue<T>(
    private val handle: SavedStateHandle,
    private val default: T,
) : ReadWriteProperty<Any?, T> {

    override fun getValue(thisRef: Any?, property: KProperty<*>): T {
        return handle.get<T>(property.name) ?: default
    }

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        handle[property.name] = value
    }
}
```

- For primitives, `String` and enums. A `@Serializable` type goes through the official `androidx.lifecycle.serialization.saved(serializer = ...)` delegate.
- Save only what the user would lose on process death (input, selection, scroll target), not data that is reloaded anyway.
- Koin passes `SavedStateHandle` into `viewModelOf(::XViewModel)` automatically; Hilt injects it into `@HiltViewModel` constructors.

### Compose stability

- `State`, `Event`, `Effect` and every `Ui*` model are `@Immutable`.
- Collections in them are `ImmutableList` / `ImmutableSet` / `ImmutableMap` from kotlinx.collections.immutable.
- Domain models stay free of Compose annotations; stability is a presentation concern.
- Never pass `Flow` or the ViewModel into a composable below the screen.

## Navigation — Navigation3 + Koin

Each screen is a `NavKey` plus a `navEntry` in its Koin module. Each tab or pager page is a `TabGroupKey` subtype plus a `tabEntry`.
Reference implementation: fitspot-kmm `utils/Navigator.kt`, `utils/ModuleExt.kt`, `utils/NavKeyProviderInstaller.kt`,
`utils/RememberNavBackStack.kt`, `utils/NavigationEntries.kt`, `utils/NavigateWithResult.kt`, `utils/KoinTabsExt.kt`.
When setting up a new project, port these files (rewritten to `kotlin-style`) into `utils/navigation` or `:core`.

### Pieces

| Piece                                   | What it does                                                                     |
|-----------------------------------------|----------------------------------------------------------------------------------|
| `NavKey`                                | `@Serializable object` / `data class` — screen identity and arguments            |
| `Module.navEntry(serializer) { key -> }`| registers the composable for a key and its polymorphic serializer                |
| `NavKeyProviderInstaller`               | collected from Koin to build the `SavedStateConfiguration` of the back stack     |
| `rememberKoinNavBackStack(start)`       | back stack that survives process death with every registered key serializer     |
| `INavigator` / `Navigator`              | Koin singleton over the back stack: `navigateTo`, `replaceTo`, `navigateUp`, `navigateUp(to)`, `navigateUpWith(result)` |
| `NavigationResultBus`                   | Koin singleton, conflated channel per producer key                               |
| `OnNavigationResult<T>(producerKey)`    | consumer side — receives `NavResult.Value` or `NavResult.Canceled`              |
| `NavigationResultBackStackObserver()`   | placed next to `NavDisplay`, sends `Canceled` and cleans channels on pop         |
| `TabGroupKey`, `tabEntry<G, K>`, `TabHost(activeKey)` | tabs, bottom bars and pagers inside one screen                     |

### Keys

```kotlin
@Serializable
data object OrdersNavKey : NavKey

@Serializable
data class OrderDetailsNavKey(val orderId: String) : NavKey
```

### Screen registration

The screen's Koin module registers its use cases, its ViewModel and its entry:

```kotlin
val orderDetailsModule: Module = module {
    factoryOf(::GetOrderUseCase)
    viewModelOf(::OrderDetailsViewModel)

    navEntry(OrderDetailsNavKey.serializer()) { key ->
        val navigator = koinInject<INavigator>()

        OrderDetailsScreen(
            viewModel = koinViewModel { parametersOf(key.orderId) },
            onOpenCustomer = { customerId -> navigator.navigateTo(CustomerNavKey(customerId = customerId)) },
            onBack = { navigator.navigateUp() },
        )
    }
}
```

- `INavigator` is injected only in `navEntry` / `tabEntry` blocks, never into a ViewModel.
- `replaceTo` when the current screen must not stay in the back stack (splash, step flows).
- `navigateUp(to = key)` pops back to `key`, or resets the stack to it when it is not there (sign-out).
- Every module is listed in `InitKoin.kt`.

### Host

```kotlin
navigator.backStack = rememberKoinNavBackStack(StartNavKey)

NavigationResultBackStackObserver(navigator = navigator)

NavDisplay(
    modifier = Modifier.fillMaxSize(),
    onBack = navigator::navigateUp,
    entries = navigator.backStack.rememberNavEntries(
        entryDecorators = persistentListOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
    ),
)
```

`rememberViewModelStoreNavEntryDecorator` scopes `koinViewModel()` to the entry: the ViewModel lives while the key is in the back stack.

### Result back

Consumer — the producer key is kept in `rememberSaveable`, because the consumer leaves composition while the producer is on top:

```kotlin
navEntry(OrdersNavKey.serializer()) {
    val navigator = koinInject<INavigator>()
    val viewModel = koinViewModel<OrdersViewModel>()
    var filterKey: OrderFilterNavKey? by rememberSaveable(stateSaver = OrderFilterNavKey.Saver) {
        mutableStateOf(null)
    }

    OnNavigationResult<OrderFilter>(filterKey) { result ->
        when (result) {
            is NavResult.Value -> viewModel.event(Event.FilterChanged(filter = result.value))
            NavResult.Canceled -> Unit
        }
    }

    OrdersScreen(
        viewModel = viewModel,
        onOpenFilter = {
            val target = OrderFilterNavKey(current = viewModel.state.value.filterId)

            filterKey = target
            navigator.navigateTo(target)
        },
    )
}
```

Producer:

```kotlin
navEntry(OrderFilterNavKey.serializer()) {
    val navigator = koinInject<INavigator>()

    OrderFilterScreen(
        viewModel = koinViewModel(),
        onApply = { filter -> navigator.navigateUpWith(filter) },
        onBack = { navigator.navigateUp() },
    )
}
```

A data-class key needs a `Saver` kept next to the key. Result routing uses the key's `hashCode`, so data-class equality makes the restored key match.

### Tabs and pagers

One screen hosts N sub-screens (bottom bar, tab strip, `HorizontalPager`).

- DI (`tabEntry`) — how to render tab X.
- ViewModel — which tabs are visible, their order, labels, icons and which one is selected.
- Host screen — draws the bar / pager from `state.tabs` and renders the active key with `TabHost`.

```kotlin
interface HomeContract {

    @Immutable
    sealed interface HomeTabKey : TabGroupKey {
        data object Feed : HomeTabKey
        data class Profile(val header: UiProfileHeader) : HomeTabKey
    }

    @Immutable
    data class State(
        val tabs: ImmutableList<UiHomeTab> = persistentListOf(),
        val selectedTab: KClass<out HomeTabKey> = HomeTabKey.Feed::class,
        val header: UiProfileHeader = UiProfileHeader(),
    )

    @Immutable
    sealed interface Event {
        data class TabSelected(val tab: KClass<out HomeTabKey>) : Event
    }
}

@Immutable
data class UiHomeTab(
    val keyClass: KClass<out HomeTabKey>,
    val label: StringResource,
    val icon: DrawableResource,
)
```

```kotlin
val homeModule: Module = module {
    viewModelOf(::HomeViewModel)
    viewModelOf(::FeedViewModel)

    navEntry(HomeNavKey.serializer()) {
        HomeScreen(viewModel = koinViewModel())
    }

    tabEntry<HomeTabKey, HomeTabKey.Feed> {
        val navigator = koinInject<INavigator>()

        FeedTab(
            viewModel = koinViewModel(),
            onOpenPost = { postId -> navigator.navigateTo(PostNavKey(postId = postId)) },
        )
    }

    tabEntry<HomeTabKey, HomeTabKey.Profile> { key ->
        ProfileTab(header = key.header)
    }
}
```

```kotlin
TabHost(activeKey = state.toActiveTabKey())
```

```kotlin
private fun HomeContract.State.toActiveTabKey(): HomeTabKey {
    return when (selectedTab) {
        HomeTabKey.Feed::class -> HomeTabKey.Feed
        HomeTabKey.Profile::class -> HomeTabKey.Profile(header = header)
        else -> error("Unknown tab: $selectedTab")
    }
}
```

With a pager, each page calls `TabHost(activeKey = state.tabs[page].toKey(state))`; the selected page syncs with `state.selectedTab` through `Event.TabSelected`.

Rules:

- Group: `sealed interface <Name>TabKey : TabGroupKey`; `data object` for a tab without payload, `data class` when the host passes data.
- Selection is by `KClass`, never by index.
- `tabEntry` blocks are full composables: `koinViewModel`, `koinInject`, `OnNavigationResult` work inside.
- `TabHost` fails fast on duplicate or missing registrations.

### Checklist for a new screen

- `@Serializable` `NavKey`.
- Koin module in `di/`: `factoryOf` use cases, `viewModelOf` ViewModel, `navEntry` (and `tabEntry` for tabs).
- `INavigator` only inside entry blocks; navigation callbacks passed to the screen.
- Module added to `InitKoin.kt`.

## Navigation — Navigation3 + Hilt (Android only)

Hilt cannot hold composable registrations the way Koin `navEntry` does, so entries are plain values:
each feature exposes `val <Feature>NavEntries`, `:app` calls them by name inside `entryProvider { }`.
The navigator travels through a static `CompositionLocal`, not through DI.

This is our own design, not yet proven on a project. The first project that uses it validates it and updates this file.

### Pieces

| Piece                                 | What it does                                                                 |
|---------------------------------------|------------------------------------------------------------------------------|
| `NavKey`                              | `@Serializable object` / `data class` — screen identity and arguments        |
| `NavEntries`                          | `typealias NavEntries = EntryProviderScope<NavKey>.() -> Unit`               |
| `<Feature>NavEntries`                 | one value per feature with all its `entry<Key> { }` blocks                   |
| `Navigator`                           | wraps the back stack: `navigateTo`, `replaceTo`, `navigateUp`, `navigateUp(to)`, `navigateUpWith(result)` |
| `LocalNavigator`                      | `staticCompositionLocalOf<Navigator>`                                        |
| `NavigationResultBus`                 | owned by `Navigator`; same semantics as in the Koin setup                    |
| `TabGroupKey`, `tabEntries { }`, `TabHost(activeKey, entries)` | tabs and pagers inside one screen                   |

### Navigator

```kotlin
val LocalNavigator: ProvidableCompositionLocal<Navigator> = staticCompositionLocalOf {
    error("Navigator is not provided")
}

@Stable
class Navigator(val backStack: NavBackStack<NavKey>) {

    val resultBus: NavigationResultBus = NavigationResultBus()

    fun navigateTo(key: NavKey) {
        backStack += key
    }

    fun replaceTo(key: NavKey) {
        backStack[backStack.lastIndex] = key
    }

    fun navigateUp() {
        backStack.removeLastOrNull()
    }

    fun navigateUp(to: NavKey) {
        val index = backStack.indexOf(to)

        if (index < 0) {
            backStack.clear()
            backStack += to

            return
        }

        while (backStack.lastIndex > index) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun <T : Any> navigateUpWith(result: T) {
        resultBus.sendResult(producerKey = backStack.last(), result = result)

        navigateUp()
    }
}

@Composable
fun rememberNavigator(start: NavKey): Navigator {
    val backStack = rememberNavBackStack(start)

    return remember(backStack) { Navigator(backStack = backStack) }
}
```

`NavigationResultBus`, `NavResult`, `OnNavigationResult` and `NavigationResultBackStackObserver` are ported from the Koin setup;
they take the bus from `LocalNavigator.current.resultBus` instead of `koinInject()`.

### Feature entries

```kotlin
typealias NavEntries = EntryProviderScope<NavKey>.() -> Unit

val OrdersNavEntries: NavEntries = {
    entry<OrdersNavKey> {
        val navigator = LocalNavigator.current

        OrdersScreen(
            viewModel = hiltViewModel(),
            onOpenOrder = { orderId -> navigator.navigateTo(OrderDetailsNavKey(orderId = orderId)) },
        )
    }

    entry<OrderDetailsNavKey> { key ->
        val navigator = LocalNavigator.current

        OrderDetailsScreen(
            viewModel = hiltViewModel<OrderDetailsViewModel, OrderDetailsViewModel.Factory>(
                creationCallback = { factory -> factory.create(orderId = key.orderId) },
            ),
            onBack = { navigator.navigateUp() },
        )
    }
}
```

The file lives in the feature's `presentation/navigation` package, next to its keys.

### ViewModel with key arguments

```kotlin
@HiltViewModel(assistedFactory = OrderDetailsViewModel.Factory::class)
class OrderDetailsViewModel @AssistedInject constructor(
    @Assisted private val orderId: String,
    private val getOrderByUseCase: GetOrderByUseCase,
) : ViewModel(), UnidirectionalViewModel<State, Event, Effect> {

    // state, effect, event() — see section "MVI"

    @AssistedFactory
    interface Factory {
        fun create(orderId: String): OrderDetailsViewModel
    }
}
```

### Host in `:app`

```kotlin
@Composable
fun AppNavigation(modifier: Modifier = Modifier) {
    val navigator = rememberNavigator(start = HomeNavKey)

    CompositionLocalProvider(LocalNavigator provides navigator) {
        NavigationResultBackStackObserver(navigator = navigator)

        NavDisplay(
            modifier = modifier,
            backStack = navigator.backStack,
            onBack = navigator::navigateUp,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                HomeNavEntries()
                OrdersNavEntries()
                ProfileNavEntries()
            },
        )
    }
}
```

`rememberViewModelStoreNavEntryDecorator` scopes `hiltViewModel()` to the entry.

### Tabs and pagers

Same split as with Koin: the ViewModel owns the visible tabs and selection, the entries know how to render a tab, the host draws the bar and calls `TabHost`.
Registrations are a value instead of DI definitions.

```kotlin
@Immutable
class TabEntries<G : TabGroupKey> internal constructor(
    val content: Map<KClass<out G>, @Composable (G) -> Unit>,
)

class TabEntriesBuilder<G : TabGroupKey> {

    @PublishedApi
    internal val entries: MutableMap<KClass<out G>, @Composable (G) -> Unit> = mutableMapOf()

    inline fun <reified K : G> tab(noinline content: @Composable (K) -> Unit) {
        check(K::class !in entries) { "Duplicate tab: ${K::class}" }

        entries[K::class] = @Composable { key: G -> content(key as K) }
    }
}

fun <G : TabGroupKey> tabEntries(block: TabEntriesBuilder<G>.() -> Unit): TabEntries<G> {
    val builder = TabEntriesBuilder<G>().apply(block)

    return TabEntries(content = builder.entries.toMap())
}

@Composable
fun <G : TabGroupKey> TabHost(
    modifier: Modifier = Modifier,
    activeKey: G,
    entries: TabEntries<G>,
) {
    val content = entries.content[activeKey::class] ?: error("No tab registered for ${activeKey::class}")

    Box(modifier = modifier) {
        content(activeKey)
    }
}
```

```kotlin
val HomeTabEntries: TabEntries<HomeTabKey> = tabEntries {
    tab<HomeTabKey.Feed> {
        val navigator = LocalNavigator.current

        FeedTab(
            viewModel = hiltViewModel(),
            onOpenPost = { postId -> navigator.navigateTo(PostNavKey(postId = postId)) },
        )
    }

    tab<HomeTabKey.Profile> { key ->
        ProfileTab(header = key.header)
    }
}

TabHost(activeKey = state.toActiveTabKey(), entries = HomeTabEntries)
```

### Checklist for a new screen

- `@Serializable` `NavKey` in the feature's `presentation/navigation`.
- `entry<Key> { }` added to the feature's `<Feature>NavEntries`.
- ViewModel through `hiltViewModel()`; key arguments through an assisted factory.
- Navigation through `LocalNavigator.current`, only inside entry blocks; the ViewModel never sees it.
- A new feature's `<Feature>NavEntries()` called in `:app`'s `entryProvider { }`.

## DI

KMM / CMP — **Koin** (DSL, no Koin Annotations: they need KSP).
Android only — **Hilt**.

### Placement

All DI modules of a Gradle module live in its `di` package, at the root of the module's package tree:

```
<module>/
├── data/
├── domain/
├── presentation/
├── infrastructure/
└── di/
```

- Single-module project: one `di` package for the whole app. Never a `di` sub-package per feature.
- Multi-module project: each Gradle module has its own `di` package; `:app` includes them all.

### Koin

One module per concern: app-wide pieces (network, database, settings, navigation) and one module per screen.

```kotlin
val networkModule: Module = module {
    single<Json> { AppJson }
    single<HttpClient> { createHttpClient(engine = get(), json = get()) }
}

val ordersDataModule: Module = module {
    singleOf(::OrdersApiService)
    singleOf(::OrdersApiDataSource)
    singleOf(::OrdersRepositoryImpl) bind OrdersRepository::class
}

val orderDetailsModule: Module = module {
    factoryOf(::GetOrderByUseCase)
    viewModelOf(::OrderDetailsViewModel)

    navEntry(OrderDetailsNavKey.serializer()) { key -> /* section "Navigation — Navigation3 + Koin" */ }
}
```

- Services, data sources, repositories: `singleOf`. Use cases: `factoryOf`. ViewModels: `viewModelOf`.
- Repository implementations are bound to their `domain/contracts` interface with `bind`.
- ViewModel arguments from a key: `koinViewModel { parametersOf(key.orderId) }`.

Platform pieces are an `expect val` module in common code with `actual` modules per platform:

```kotlin
// commonMain
expect val platformModule: Module

// androidMain
actual val platformModule: Module = module {
    single<HttpClientEngine> { OkHttp.create() }
    single<Clipboard> { Clipboard.create(platform = PlatformContext(context = androidContext())) }
}

// iosMain
actual val platformModule: Module = module {
    single<HttpClientEngine> { Darwin.create() }
    single<Clipboard> { Clipboard.create(platform = PlatformContext()) }
}
```

Start-up in one place:

```kotlin
fun initKoin(platform: KoinAppDeclaration = {}) {
    startKoin {
        platform()

        modules(
            platformModule,
            networkModule,
            ordersDataModule,
            ordersModule,
            orderDetailsModule,
        )
    }
}
```

Android calls it from `Application.onCreate` with `androidContext(this)`, iOS from `MainViewController`.

### Hilt

```kotlin
@Module
@InstallIn(SingletonComponent::class)
abstract class OrdersDataModule {

    @Binds
    abstract fun bindOrdersRepository(impl: OrdersRepositoryImpl): OrdersRepository
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient, json: Json): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BuildConfig.API_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }
}
```

- Classes with an `@Inject constructor` (use cases, data sources, repository implementations) need no module entry.
- Interfaces are bound with `@Binds` in an abstract module; third-party objects with `@Provides` in an `object` module.
- ViewModels: `@HiltViewModel`; key arguments through an assisted factory (section "Navigation — Navigation3 + Hilt (Android only)").
- Navigation is not in DI — it goes through `LocalNavigator`.

## Build logic

Reference implementation: `~/Projects/goodyear/iosix-sdk-kmm` (`build-logic/`, `.github/workflows/`, `detekt.yml`).

### Layout

```
<project>/
├── build-logic/
│   ├── settings.gradle.kts
│   └── convention/
│       ├── build.gradle.kts
│       └── src/main/kotlin/
│           ├── ProjectConventionPlugin.kt
│           ├── BuildProperties.kt        findPropertyOrTakeLocal
│           ├── ConfigureAndroid.kt       defaults + configureApplication { }
│           ├── ConfigureKotlin.kt        targets, jvmTarget, compiler options
│           ├── ConfigureIos.kt           configureIos { }
│           └── ConfigureDetekt.kt        configureDetekt()
│   └── detekt-rules/                     kotlin-style rule set, from assets/detekt/detekt-rules
├── detekt.yml                            from assets/detekt/detekt.yml
├── gradle/libs.versions.toml             every dependency and plugin version
├── settings.gradle.kts                   pluginManagement { includeBuild("build-logic") }
└── <modules>/build.gradle.kts            plugins, configure* calls, dependencies, module tasks
```

`build-logic/settings.gradle.kts` reads the same catalog:

```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        google()
        mavenCentral()
    }

    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
include(":convention")
```

`convention/build.gradle.kts` — `kotlin-dsl`, AGP and Kotlin Gradle plugins as `compileOnly`/`implementation` from the catalog, plugins registered in `gradlePlugin { }` with ids from the catalog's `[plugins]`.

### What goes where

| Module build file (repeated on purpose)        | build-logic (written once)                              |
|------------------------------------------------|---------------------------------------------------------|
| `plugins { }` — every plugin the module uses   | SDK levels, JVM target, compile options, packaging      |
| `dependencies { }` / `sourceSets { }` deps     | Kotlin targets and compiler options                     |
| module-specific tasks and their wiring         | iOS framework setup (`configureIos { }`)                |
| parameters: `configureApplication(...)`, `configureIos { }` | version and `applicationId` handling, signing, detekt |

The convention plugin applies no plugins itself: modules list their plugins, the convention plugin configures the ones it finds.

```kotlin
class ProjectConventionPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.withPlugin("com.android.application") {
            target.configureAndroidApplicationDefaults()
        }

        target.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            target.configureKotlinMultiplatformDefaults()
        }

        target.pluginManager.withPlugin("dev.detekt") {
            target.configureDetekt()
        }
    }
}
```

### Parameters from CI or local.properties

```kotlin
fun Project.findPropertyOrTakeLocal(key: String): String? {
    val gradleProperty = findProperty(key)?.toString()?.trim()?.takeIf { it.isNotBlank() }

    return gradleProperty ?: localProperties()[key]?.toString()?.trim()?.takeIf { it.isNotBlank() }
}
```

Order: `-Pkey=value` (CI) → `local.properties` (developer machine). `local.properties` is git-ignored.

### Application id and version

Every app module declares its `applicationId` through the DSL; version comes from parameters with local defaults `1.0.0 (1)`.

```kotlin
fun Project.configureApplication(applicationId: String) {
    val versionName = findPropertyOrTakeLocal("versionName") ?: "1.0.0"
    val versionCode = findPropertyOrTakeLocal("versionCode")?.toInt() ?: 1

    extensions.configure<ApplicationExtension> {
        defaultConfig {
            this.applicationId = applicationId
            this.versionName = versionName
            this.versionCode = versionCode
        }
    }
}
```

```kotlin
// androidApp/build.gradle.kts
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.project.convention)
}

configureApplication(applicationId = "com.example.app")

dependencies {
    implementation(projects.composeApp)
}
```

Signing values (store password, key alias, key password) come through `findPropertyOrTakeLocal` too.

iOS app version lives in an `.xcconfig` (`MARKETING_VERSION = 1.0.0`, `CURRENT_PROJECT_VERSION = 1`); CI overrides them in the `xcodebuild` call.
A shared framework's bundle id and version go through `configureIos { bundleId = …; shortVersion = … }`.

### CI

GitHub Actions passes versions and secrets as Gradle properties:

```yaml
- name: Build release bundle
  run: >
    ./gradlew :androidApp:bundleRelease
    -PversionName=${{ inputs.version }}
    -PversionCode=${{ github.run_number }}
    -Psigning.storePassword=${{ secrets.SIGNING_STORE_PASSWORD }}
    -Papi.url=${{ secrets.API_URL }}
```

Secrets: `local.properties` locally, GitHub secrets on CI. Nothing secret in the repository, the catalog or `gradle.properties`.

### Build constants

Android only — `BuildConfig` fields in `defaultConfig` / build types, values from `findPropertyOrTakeLocal`.

KMM / CMP — **BuildKonfig** (`com.codingfeline.buildkonfig`) generates an `object` in `commonMain`, so iOS and Android read the same constants.
Checked on 2026-11-27: it does not use KSP (own Gradle task), AGP 9 support issues (#261, #317) are closed, v0.24.1 is built against AGP 9.5.1.
Before adding it, re-check the latest release and open issues against the project's AGP and Kotlin versions and tell the user the result.

```kotlin
buildkonfig {
    packageName = "com.example.app"

    defaultConfigs {
        val apiUrl = requireNotNull(findPropertyOrTakeLocal("api.url"))

        buildConfigField(FieldSpec.Type.STRING, "API_URL", apiUrl)
    }
}
```

If BuildKonfig does not work with the project, write a small task in `build-logic` that generates
`object BuildConstants { const val … }` into `build/generated/source/buildConstants/commonMain` and adds that directory to `commonMain`.

### KSP check

Run before adding KSP to any module, and before choosing Room, Ktorfit or any other KSP-based library.
Report the result to the user before writing code.

State on 2026-11-27 (google/ksp#2476 "Support `com.android.kotlin.multiplatform.library`", still open):

- KSP applies to `com.android.kotlin.multiplatform.library` modules; processors are added per target
  (`kspAndroid`, `kspIosArm64`, `kspIosSimulatorArm64`, …).
- 2.3.6 (PR #2777) registers KSP output for the Android-KMP plugin — fixes ignored generated Java sources (#2744)
  and the `extractAndroidMainAnnotations` implicit dependency. The old manual `dependsOn` workaround now causes a
  circular task dependency and must not be added (last comment in #2476, consistent with #2777).
- 2.3.12 (#3128) fixes the implicit dependency between KSP output and Android Lint tasks.
- Still reported, not confirmed fixed: no `kspCommonMainMetadata` with the new plugin (processors that generate
  into common code, e.g. Ktorfit, kotlinx-schema), and `kspAndroidMainProcessorClasspath` not extending `kspAndroid`
  in custom setups (workaround from chrisbanes in #2476).

Steps:

1. Take the newest KSP release for the project's Kotlin version, at least 2.3.12.
2. Re-read #2476 and the KSP release notes since 2.3.12: `gh api repos/google/ksp/issues/2476 --jq '.state'`,
   `gh api repos/google/ksp/releases --jq '.[0:5][] | .tag_name'`.
3. Decide per library:
   - per-target processors (Room KMP, Hilt / Dagger on Android) → allowed; verify with one real build of the module;
   - processors that need `kspCommonMainMetadata` (Ktorfit, other common-code generators) → only after a trial build
     proves generation works; otherwise plain Ktor;
   - Room fails in the trial build → SQLDelight.
4. A library that needs kapt or a non-KSP processor: stop and tell the user before writing code around it.

Android application modules and plain Android library modules are not affected by #2476.

### Static analysis — detekt

**detekt 2.0.0-alpha.6** (`dev.detekt`). The last stable 1.23.8 (February 2025) embeds Kotlin 2.0.21 and fails on
JDK 25 daemons (checked on iosix-sdk-kmm: `> 25.0.3`); 2.0.0-alpha.6 is built against Kotlin 2.4.10, AGP 9.3.1 and
tested on JDK 25. Move to the stable 2.0.0 when it is released.

detekt only reports. `autoCorrect = false` everywhere: formatting fixes are proposed by the code-review agent and
applied after the user accepts them, never rewritten by detekt.

#### Files copied at scaffolding

From this skill's `assets/detekt/`:

| Asset                        | Goes to                              | What it is                                    |
|------------------------------|--------------------------------------|-----------------------------------------------|
| `detekt.yml`                 | repository root                      | config on top of detekt defaults              |
| `detekt-rules/`              | `build-logic/detekt-rules/`          | `kotlin-style` rule set (custom rules)        |

`build-logic/settings.gradle.kts` adds `include(":detekt-rules")`; the root `settings.gradle.kts` has
`includeBuild("build-logic")` both inside `pluginManagement { }` and at top level, so `"build-logic:detekt-rules"`
resolves as a dependency.

Catalog entries:

```toml
[versions]
detekt = "2.0.0-alpha.6"
compose-rules = "0.6.8"

[libraries]
detekt-api = { module = "dev.detekt:detekt-api", version.ref = "detekt" }
detekt-ktlint = { module = "dev.detekt:detekt-rules-ktlint-wrapper", version.ref = "detekt" }
compose-rules-detekt = { module = "io.nlopez.compose.rules:detekt", version.ref = "compose-rules" }

[plugins]
detekt = { id = "dev.detekt", version.ref = "detekt" }
```

#### Convention plugin

Every module that runs detekt gets the same plugins and the same sources — config validation fails when a module
lacks a plugin whose section is in `detekt.yml` ("Property 'Compose' is misspelled or does not exist").

```kotlin
fun Project.configureDetekt() {
    val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

    extensions.configure<DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("detekt.yml"))
        autoCorrect = false
        parallel = true
        source.setFrom(layout.projectDirectory.dir("src"))
    }

    dependencies {
        add("detektPlugins", "build-logic:detekt-rules")
        add("detektPlugins", libs.findLibrary("detekt-ktlint").get())
        add("detektPlugins", libs.findLibrary("compose-rules-detekt").get())
    }
}
```

`source.setFrom(src)` matters for KMP: without it the plain `detekt` task is `NO-SOURCE` there, detekt 2 only
creates per-source-set tasks (`detektCommonMainSourceSet`, …). With it, `./gradlew detekt` checks every source set.

Rules that need type resolution (`NamedArguments`, `ForbiddenMethodCall`, …) run only in the
`detektMain<Target>` tasks; the custom rule set does not need it and runs in plain `detekt`.

#### What the config enforces

| Source                  | Rules                                                                                                      |
|-------------------------|------------------------------------------------------------------------------------------------------------|
| `kotlin-style` (custom) | `BlockBodyFunction`, `ExplicitPropertyType` (`const val` exempt), `BackingPropertyExposure` (`_x` exposed via `get()`), `UnnamedArguments` (3+ arguments; bare literals — one number or string allowed in plain code, every literal named inside composables), `UnnamedCopyArguments`, `ComposableModifierFirst`, `ComposableParameterPerLine` (3+), `ForbiddenCalls` (`runCatching`, `ArrayList`, `HashMap`, `HashSet`, `LinkedHashMap`, `LinkedHashSet`, `currentTimeMillis`, `nanoTime`), `DurationOverNumbers` (numbers in `delay` / `withTimeout` / `debounce` / `sample` / `timeout`, number-typed `*Millis` / `*Seconds` / … properties and parameters) |
| detekt                  | `MaxLineLength` 110, `EnumNaming` PascalCase, `ClassOrdering`, `DataClassShouldBeImmutable`; `ExpressionBodySyntax` off |
| ktlint wrapper          | formatting (indentation, blank lines, trailing commas, spacing); `FunctionSignature`, `ClassSignature`, `FunctionExpressionBody`, `EnumEntryNameCase`, `NoEmptyFirstLineInClassBody`, `MaximumLineLength` off — they contradict `kotlin-style` |
| compose-rules           | Compose correctness; `ComposableParamOrder` and `LambdaParameterEventTrailing` off — modifier goes first   |

What detekt cannot check stays with the reviewer: blank lines between logical blocks and UI calls, parameter order by
meaning, lookup names (`getXBy`, `findAllXFrom`), declaration order by visibility, local values without types, `Flow`
only for changing data, layer boundaries.

`UnnamedArguments` cannot see whether a call goes to Java. For Java APIs that do not allow named arguments, suppress
at the call: `@Suppress("UnnamedArguments")`.

#### Running

- `./gradlew detekt` before work is reported as done.
- After changing the custom rules run `./gradlew --stop`: the daemon keeps the old rules jar loaded.
- `detekt-baseline.xml` only for legacy code taken over by the project; new code never goes into the baseline.
- The `kotlin-style` rules were checked on a probe project (JVM + KMP modules): every rule fires on its violation and
  code written by `kotlin-style` produces no findings.

## Multi-module projects

```
<project>/
├── :app        application entry, navigation host, wiring of every feature
├── :core       base pieces: MVI, navigation infrastructure, network, database, logging, utils
├── :uikit      theme, colors, typography, components
├── :feature1
└── :feature2
    └── com.example.feature2/
        ├── data/
        ├── domain/
        ├── di/
        ├── presentation/
        ├── infrastructure/
        └── contracts/
```

Packages inside a feature follow section "Architecture"; the only addition is `contracts/`.

### Dependency rules

| Module      | May depend on                                       |
|-------------|-----------------------------------------------------|
| `:app`      | everything                                          |
| `:featureX` | `:core`, `:uikit`, other base modules               |
| `:uikit`    | `:core` only when it needs base utilities           |
| `:core`     | nothing in the project                              |

A feature never depends on another feature and never duplicates logic that exists elsewhere.

### Contracts

What a feature needs from outside is declared in its `contracts` package: data, navigation, UI and logic.
`:app` implements these interfaces using the public API of other features and binds them in its DI.

Start with one interface per feature. Split navigation and UI out only when the feature needs them:

| Contract                       | Holds                                                   |
|--------------------------------|---------------------------------------------------------|
| `<Feature>ModuleContract`      | data and logic the feature takes from outside           |
| `<Feature>ModuleNavContract`   | navigation out of the feature, when there is any        |
| `<Feature>ModuleUiContract`    | composables rendered by other features, when there are any |

```kotlin
// :orders — contracts/OrdersModuleContract.kt
interface OrdersModuleContract {
    suspend fun getCurrentCustomer(): OrdersCustomer
}

// :orders — contracts/OrdersModuleNavContract.kt
interface OrdersModuleNavContract {
    fun openCustomer(customerId: String)
}

// :orders — contracts/OrdersModuleUiContract.kt
interface OrdersModuleUiContract {

    @Composable
    fun CustomerBadge(modifier: Modifier, customerId: String)
}
```

`OrdersCustomer` is a model of the `:orders` feature itself, in its domain; `:app` maps the other feature's model to it.

```kotlin
// :app
class OrdersModuleContractImpl(private val profileRepository: ProfileRepository) : OrdersModuleContract {

    override suspend fun getCurrentCustomer(): OrdersCustomer {
        val profile = profileRepository.getCurrentProfile()

        return OrdersCustomer(id = profile.id.value, name = profile.displayName)
    }
}

class OrdersModuleNavContractImpl(private val navigator: INavigator) : OrdersModuleNavContract {

    override fun openCustomer(customerId: String) {
        navigator.navigateTo(ProfileNavKey(userId = customerId))
    }
}
```

```kotlin
// :app — di/FeatureContractsModule.kt
val featureContractsModule: Module = module {
    singleOf(::OrdersModuleContractImpl) bind OrdersModuleContract::class
    singleOf(::OrdersModuleNavContractImpl) bind OrdersModuleNavContract::class
    singleOf(::OrdersModuleUiContractImpl) bind OrdersModuleUiContract::class
}
```

- A feature uses its contracts like any other dependency: injected into repositories, use cases or entry blocks.
- Every feature is connected to `:app` one way or another — `:app` installs it into the app flow.
- The `domain/contracts` package keeps repository and service interfaces of the feature itself; `contracts/` at the
  feature root holds only the `<Feature>Module*Contract` interfaces.

### DI and navigation

- Each module has its own `di` package. `:app` lists every module's DI modules in `initKoin` (Koin) or relies on `@InstallIn` (Hilt).
- Koin: a feature registers its own `navEntry` / `tabEntry` in its DI modules.
- Hilt: a feature exposes `<Feature>NavEntries`; `:app` calls them inside `entryProvider { }`.
- `NavKey`s of a feature are public, so `:app` can navigate to them when implementing other features' navigation contracts.

### Build

Every module's build file lists its plugins and dependencies explicitly; shared configuration comes from `build-logic` (section "Build logic").
Type-safe project accessors (`projects.feature1`) are enabled in `settings.gradle.kts`.
