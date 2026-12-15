# Benchmark-only instrumentation boundary for target-owned runtime dependencies.
# All shared type/member references are inventoried from pre-R8 AndroidX Test
# framework and instrumentation .class files, including APIs already retained
# by a previous target build. Facade owners, superclasses, interfaces and
# descriptor types are retained so target optimization cannot relocate their ABI.
# Exact inventory: 152 types, 133 methods, 22 fields. Method bodies may optimize.
# Two app metadata classes retain only the permission snapshot used by reports.
# No package/member wildcards; production release uses none of these rules.

-keep,allowoptimization class androidx.concurrent.futures.AbstractResolvableFuture {
    void addListener(java.lang.Runnable,java.util.concurrent.Executor);
    boolean cancel(boolean);
    java.lang.Object get();
    java.lang.Object get(long,java.util.concurrent.TimeUnit);
    java.lang.Object getUninterruptibly(java.util.concurrent.Future);
    boolean isCancelled();
    boolean isDone();
}

-keep,allowoptimization class androidx.concurrent.futures.CallbackToFutureAdapter$Completer {
    boolean set(java.lang.Object);
    boolean setException(java.lang.Throwable);
}

-keep,allowoptimization interface androidx.concurrent.futures.CallbackToFutureAdapter$Resolver {
    java.lang.Object attachCompleter(androidx.concurrent.futures.CallbackToFutureAdapter$Completer);
}

-keep,allowoptimization class androidx.concurrent.futures.CallbackToFutureAdapter {
    com.google.common.util.concurrent.ListenableFuture getFuture(androidx.concurrent.futures.CallbackToFutureAdapter$Resolver);
}

-keep,allowoptimization class androidx.concurrent.futures.DirectExecutor {
    androidx.concurrent.futures.DirectExecutor INSTANCE;
}

-keep,allowoptimization class androidx.concurrent.futures.ResolvableFuture {
    androidx.concurrent.futures.ResolvableFuture create();
    boolean set(java.lang.Object);
    boolean setException(java.lang.Throwable);
}

-keep,allowoptimization class androidx.core.graphics.Insets {
    int bottom;
    int left;
    int right;
    int top;
}

-keep,allowoptimization class androidx.core.view.ViewCompat {
    androidx.core.view.WindowInsetsCompat getRootWindowInsets(android.view.View);
}

-keep,allowoptimization class androidx.core.view.WindowInsetsCompat$Type {
    int displayCutout();
    int ime();
    int systemBars();
}

-keep,allowoptimization class androidx.core.view.WindowInsetsCompat {
    androidx.core.graphics.Insets getInsets(int);
}

-keep,allowoptimization class androidx.lifecycle.Lifecycle$State {
    androidx.lifecycle.Lifecycle$State CREATED;
    androidx.lifecycle.Lifecycle$State DESTROYED;
    androidx.lifecycle.Lifecycle$State RESUMED;
    androidx.lifecycle.Lifecycle$State STARTED;
    androidx.lifecycle.Lifecycle$State[] values();
}

-keep,allowoptimization class androidx.lifecycle.Lifecycle {
    androidx.lifecycle.Lifecycle$State getCurrentState();
}

-keep,allowoptimization class androidx.tracing.Trace {
    void beginSection(java.lang.String);
    void endSection();
    void forceEnableAppTracing();
}

-keep,allowoptimization interface com.google.common.util.concurrent.ListenableFuture {
    void addListener(java.lang.Runnable,java.util.concurrent.Executor);
}

-keep,allowoptimization class dev.blackwhite.phone.platform.FocusPermissions {
    <init>(android.content.Context);
    dev.blackwhite.phone.platform.PermissionStatus snapshot();
}

-keep,allowoptimization class dev.blackwhite.phone.platform.PermissionStatus {
    boolean getAccessibilityEnabled();
    boolean getServiceConnected();
    boolean getUsageAccess();
    boolean isDefaultHome();
}

-keep,allowoptimization class kotlin.ExceptionsKt {
}

-keep,allowoptimization class kotlin.ExceptionsKt__ExceptionsKt {
    void addSuppressed(java.lang.Throwable,java.lang.Throwable);
}

-keep,allowoptimization interface kotlin.Function {
}

-keep,allowoptimization interface kotlin.Lazy {
    java.lang.Object getValue();
}

-keep,allowoptimization class kotlin.LazyKt {
}

-keep,allowoptimization class kotlin.LazyKt__LazyJVMKt {
    kotlin.Lazy lazy(kotlin.jvm.functions.Function0);
}

-keep,allowoptimization class kotlin.LazyKt__LazyKt {
}

-keep,allowoptimization class kotlin.Pair {
}

-keep,allowoptimization class kotlin.Result$Companion {
}

-keep,allowoptimization class kotlin.Result {
    kotlin.Result$Companion Companion;
    java.lang.Object constructor-impl(java.lang.Object);
    java.lang.Throwable exceptionOrNull-impl(java.lang.Object);
}

-keep,allowoptimization class kotlin.ResultKt {
    java.lang.Object createFailure(java.lang.Throwable);
    void throwOnFailure(java.lang.Object);
}

-keep,allowoptimization class kotlin.TuplesKt {
    kotlin.Pair to(java.lang.Object,java.lang.Object);
}

-keep,allowoptimization class kotlin.Unit {
    kotlin.Unit INSTANCE;
}

-keep,allowoptimization class kotlin.collections.CollectionsKt {
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__CollectionsJVMKt {
    java.util.List listOf(java.lang.Object);
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__CollectionsKt {
    java.util.List emptyList();
    java.util.List listOf(java.lang.Object[]);
    java.util.List listOfNotNull(java.lang.Object[]);
    void throwCountOverflow();
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__IterablesKt {
    int collectionSizeOrDefault(java.lang.Iterable,int);
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__IteratorsJVMKt {
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__IteratorsKt {
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__MutableCollectionsJVMKt {
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__MutableCollectionsKt {
    boolean addAll(java.util.Collection,java.lang.Iterable);
}

-keep,allowoptimization class kotlin.collections.CollectionsKt__ReversedViewsKt {
}

-keep,allowoptimization class kotlin.collections.CollectionsKt___CollectionsJvmKt {
}

-keep,allowoptimization class kotlin.collections.CollectionsKt___CollectionsKt {
    boolean contains(java.lang.Iterable,java.lang.Object);
    java.util.List distinct(java.lang.Iterable);
    java.lang.Object firstOrNull(java.util.List);
    java.lang.Object getOrNull(java.util.List,int);
    java.lang.Object lastOrNull(java.util.List);
    java.util.List plus(java.util.Collection,java.lang.Iterable);
    java.util.List plus(java.util.Collection,java.lang.Object);
    java.lang.Object single(java.util.List);
    java.lang.Object singleOrNull(java.util.List);
    java.util.List sorted(java.lang.Iterable);
    java.util.List take(java.lang.Iterable,int);
    java.util.List toList(java.lang.Iterable);
    java.util.Set toSet(java.lang.Iterable);
}

-keep,allowoptimization class kotlin.collections.IntIterator {
    int nextInt();
}

-keep,allowoptimization class kotlin.collections.MapsKt {
}

-keep,allowoptimization class kotlin.collections.MapsKt__MapWithDefaultKt {
}

-keep,allowoptimization class kotlin.collections.MapsKt__MapsJVMKt {
}

-keep,allowoptimization class kotlin.collections.MapsKt__MapsKt {
    java.lang.Object getValue(java.util.Map,java.lang.Object);
    java.util.Map plus(java.util.Map,kotlin.Pair);
}

-keep,allowoptimization class kotlin.collections.MapsKt___MapsJvmKt {
}

-keep,allowoptimization class kotlin.collections.MapsKt___MapsKt {
}

-keep,allowoptimization class kotlin.collections.SetsKt {
}

-keep,allowoptimization class kotlin.collections.SetsKt__SetsJVMKt {
    java.util.Set setOf(java.lang.Object);
}

-keep,allowoptimization class kotlin.collections.SetsKt__SetsKt {
    java.util.Set emptySet();
    java.util.Set mutableSetOf(java.lang.Object[]);
    java.util.Set setOf(java.lang.Object[]);
}

-keep,allowoptimization class kotlin.collections.SetsKt___SetsKt {
    java.util.Set minus(java.util.Set,java.lang.Object);
    java.util.Set plus(java.util.Set,java.lang.Iterable);
}

-keep,allowoptimization class kotlin.coroutines.AbstractCoroutineContextElement {
}

-keep,allowoptimization interface kotlin.coroutines.Continuation {
    kotlin.coroutines.CoroutineContext getContext();
    void resumeWith(java.lang.Object);
}

-keep,allowoptimization interface kotlin.coroutines.ContinuationInterceptor {
}

-keep,allowoptimization class kotlin.coroutines.ContinuationKt {
    kotlin.coroutines.Continuation createCoroutine(kotlin.jvm.functions.Function1,kotlin.coroutines.Continuation);
}

-keep,allowoptimization interface kotlin.coroutines.CoroutineContext$Element {
}

-keep,allowoptimization interface kotlin.coroutines.CoroutineContext {
}

-keep,allowoptimization class kotlin.coroutines.EmptyCoroutineContext {
    kotlin.coroutines.EmptyCoroutineContext INSTANCE;
}

-keep,allowoptimization class kotlin.coroutines.intrinsics.IntrinsicsKt {
}

-keep,allowoptimization class kotlin.coroutines.intrinsics.IntrinsicsKt__IntrinsicsJvmKt {
    kotlin.coroutines.Continuation intercepted(kotlin.coroutines.Continuation);
}

-keep,allowoptimization class kotlin.coroutines.intrinsics.IntrinsicsKt__IntrinsicsKt {
    java.lang.Object getCOROUTINE_SUSPENDED();
}

-keep,allowoptimization class kotlin.coroutines.jvm.internal.BaseContinuationImpl {
    kotlin.coroutines.Continuation create(java.lang.Object,kotlin.coroutines.Continuation);
    java.lang.Object invokeSuspend(java.lang.Object);
}

-keep,allowoptimization class kotlin.coroutines.jvm.internal.Boxing {
    java.lang.Boolean boxBoolean(boolean);
}

-keep,allowoptimization class kotlin.coroutines.jvm.internal.ContinuationImpl {
    <init>(kotlin.coroutines.Continuation);
}

-keep,allowoptimization interface kotlin.coroutines.jvm.internal.CoroutineStackFrame {
}

-keep,allowoptimization class kotlin.coroutines.jvm.internal.DebugProbesKt {
    void probeCoroutineSuspended(kotlin.coroutines.Continuation);
}

-keep,allowoptimization class kotlin.coroutines.jvm.internal.RestrictedContinuationImpl {
}

-keep,allowoptimization class kotlin.coroutines.jvm.internal.RestrictedSuspendLambda {
    <init>(int,kotlin.coroutines.Continuation);
}

-keep,allowoptimization interface kotlin.coroutines.jvm.internal.SuspendFunction {
}

-keep,allowoptimization class kotlin.coroutines.jvm.internal.SuspendLambda {
    <init>(int,kotlin.coroutines.Continuation);
}

-keep,allowoptimization class kotlin.io.CloseableKt {
    void closeFinally(java.io.Closeable,java.lang.Throwable);
}

-keep,allowoptimization class kotlin.io.FilesKt {
}

-keep,allowoptimization class kotlin.io.FilesKt__FilePathComponentsKt {
}

-keep,allowoptimization class kotlin.io.FilesKt__FileReadWriteKt {
    void writeText$default(java.io.File,java.lang.String,java.nio.charset.Charset,int,java.lang.Object);
}

-keep,allowoptimization class kotlin.io.FilesKt__FileTreeWalkKt {
}

-keep,allowoptimization class kotlin.io.FilesKt__UtilsKt {
}

-keep,allowoptimization interface kotlin.jvm.functions.Function0 {
    java.lang.Object invoke();
}

-keep,allowoptimization interface kotlin.jvm.functions.Function1 {
    java.lang.Object invoke(java.lang.Object);
}

-keep,allowoptimization interface kotlin.jvm.functions.Function2 {
    java.lang.Object invoke(java.lang.Object,java.lang.Object);
}

-keep,allowoptimization interface kotlin.jvm.functions.Function3 {
    java.lang.Object invoke(java.lang.Object,java.lang.Object,java.lang.Object);
}

-keep,allowoptimization class kotlin.jvm.internal.CallableReference {
}

-keep,allowoptimization interface kotlin.jvm.internal.FunctionBase {
}

-keep,allowoptimization class kotlin.jvm.internal.FunctionReference {
}

-keep,allowoptimization class kotlin.jvm.internal.FunctionReferenceImpl {
    <init>(int,java.lang.Object,java.lang.Class,java.lang.String,java.lang.String,int);
}

-keep,allowoptimization class kotlin.jvm.internal.Intrinsics {
    boolean areEqual(java.lang.Object,java.lang.Object);
    void checkNotNull(java.lang.Object);
    void checkNotNullExpressionValue(java.lang.Object,java.lang.String);
    void checkNotNullParameter(java.lang.Object,java.lang.String);
    void throwUninitializedPropertyAccessException(java.lang.String);
}

-keep,allowoptimization class kotlin.jvm.internal.Lambda {
    <init>(int);
}

-keep,allowoptimization class kotlin.jvm.internal.Ref$BooleanRef {
    boolean element;
    <init>();
}

-keep,allowoptimization class kotlin.jvm.internal.Ref$FloatRef {
    float element;
    <init>();
}

-keep,allowoptimization class kotlin.jvm.internal.Ref$IntRef {
    int element;
    <init>();
}

-keep,allowoptimization class kotlin.jvm.internal.Ref$LongRef {
    long element;
    <init>();
}

-keep,allowoptimization class kotlin.jvm.internal.Ref$ObjectRef {
    java.lang.Object element;
    <init>();
}

-keep,allowoptimization class kotlin.jvm.internal.Ref {
}

-keep,allowoptimization class kotlin.jvm.internal.StringCompanionObject {
    kotlin.jvm.internal.StringCompanionObject INSTANCE;
}

-keep,allowoptimization interface kotlin.jvm.internal.markers.KMappedMarker {
}

-keep,allowoptimization class kotlin.math.MathKt {
}

-keep,allowoptimization class kotlin.math.MathKt__MathHKt {
}

-keep,allowoptimization class kotlin.math.MathKt__MathJVMKt {
    int roundToInt(float);
}

-keep,allowoptimization interface kotlin.ranges.ClosedRange {
}

-keep,allowoptimization class kotlin.ranges.IntProgression {
}

-keep,allowoptimization class kotlin.ranges.IntRange {
}

-keep,allowoptimization interface kotlin.ranges.OpenEndRange {
}

-keep,allowoptimization class kotlin.ranges.RangesKt {
}

-keep,allowoptimization class kotlin.ranges.RangesKt__RangesKt {
}

-keep,allowoptimization class kotlin.ranges.RangesKt___RangesKt {
    int coerceAtLeast(int,int);
    long coerceAtLeast(long,long);
    kotlin.ranges.IntRange until(int,int);
}

-keep,allowoptimization interface kotlin.reflect.KAnnotatedElement {
}

-keep,allowoptimization interface kotlin.reflect.KCallable {
}

-keep,allowoptimization interface kotlin.reflect.KFunction {
}

-keep,allowoptimization interface kotlin.sequences.Sequence {
    java.util.Iterator iterator();
}

-keep,allowoptimization class kotlin.sequences.SequenceScope {
    java.lang.Object yield(java.lang.Object,kotlin.coroutines.Continuation);
    java.lang.Object yieldAll(kotlin.sequences.Sequence,kotlin.coroutines.Continuation);
}

-keep,allowoptimization class kotlin.sequences.SequencesKt {
}

-keep,allowoptimization class kotlin.sequences.SequencesKt__SequenceBuilderKt {
    kotlin.sequences.Sequence sequence(kotlin.jvm.functions.Function2);
}

-keep,allowoptimization class kotlin.sequences.SequencesKt__SequencesJVMKt {
}

-keep,allowoptimization class kotlin.sequences.SequencesKt__SequencesKt {
    kotlin.sequences.Sequence generateSequence(java.lang.Object,kotlin.jvm.functions.Function1);
}

-keep,allowoptimization class kotlin.sequences.SequencesKt___SequencesJvmKt {
}

-keep,allowoptimization class kotlin.sequences.SequencesKt___SequencesKt {
    kotlin.sequences.Sequence filter(kotlin.sequences.Sequence,kotlin.jvm.functions.Function1);
    kotlin.sequences.Sequence take(kotlin.sequences.Sequence,int);
    java.util.List toList(kotlin.sequences.Sequence);
}

-keep,allowoptimization class kotlin.text.StringsKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__AppendableKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__IndentKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__RegexExtensionsJVMKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__RegexExtensionsKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__StringBuilderJVMKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__StringBuilderKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__StringNumberConversionsJVMKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__StringNumberConversionsKt {
}

-keep,allowoptimization class kotlin.text.StringsKt__StringsJVMKt {
    boolean endsWith$default(java.lang.String,java.lang.String,boolean,int,java.lang.Object);
}

-keep,allowoptimization class kotlin.text.StringsKt__StringsKt {
    boolean contains$default(java.lang.CharSequence,java.lang.CharSequence,boolean,int,java.lang.Object);
    boolean isBlank(java.lang.CharSequence);
    java.lang.String substringAfterLast$default(java.lang.String,char,java.lang.String,int,java.lang.Object);
    boolean toBooleanStrict(java.lang.String);
}

-keep,allowoptimization class kotlin.text.StringsKt___StringsJvmKt {
}

-keep,allowoptimization class kotlin.text.StringsKt___StringsKt {
}

-keep,allowoptimization class kotlin.time.Duration$Companion {
}

-keep,allowoptimization class kotlin.time.Duration {
    kotlin.time.Duration$Companion Companion;
}

-keep,allowoptimization class kotlin.time.DurationKt {
    long toDuration(int,kotlin.time.DurationUnit);
}

-keep,allowoptimization class kotlin.time.DurationUnit {
    kotlin.time.DurationUnit SECONDS;
}

-keep,allowoptimization class kotlinx.coroutines.BuildersKt {
    kotlinx.coroutines.Deferred async(kotlinx.coroutines.CoroutineScope,kotlin.coroutines.CoroutineContext,kotlinx.coroutines.CoroutineStart,kotlin.jvm.functions.Function2);
    java.lang.Object runBlocking(kotlin.coroutines.CoroutineContext,kotlin.jvm.functions.Function2);
    java.lang.Object runBlocking$default(kotlin.coroutines.CoroutineContext,kotlin.jvm.functions.Function2,int,java.lang.Object);
}

-keep,allowoptimization class kotlinx.coroutines.CancellableContinuation$DefaultImpls {
    boolean cancel$default(kotlinx.coroutines.CancellableContinuation,java.lang.Throwable,int,java.lang.Object);
}

-keep,allowoptimization interface kotlinx.coroutines.CancellableContinuation {
    void invokeOnCancellation(kotlin.jvm.functions.Function1);
    void resume(java.lang.Object,kotlin.jvm.functions.Function1);
}

-keep,allowoptimization class kotlinx.coroutines.CancellableContinuationImpl {
    <init>(kotlin.coroutines.Continuation,int);
    java.lang.Object getResult();
    void initCancellability();
}

-keep,allowoptimization class kotlinx.coroutines.CoroutineDispatcher {
}

-keep,allowoptimization interface kotlinx.coroutines.CoroutineScope {
    kotlin.coroutines.CoroutineContext getCoroutineContext();
}

-keep,allowoptimization class kotlinx.coroutines.CoroutineStart {
    kotlinx.coroutines.CoroutineStart DEFAULT;
    kotlinx.coroutines.CoroutineStart UNDISPATCHED;
}

-keep,allowoptimization interface kotlinx.coroutines.Deferred {
    java.lang.Object await(kotlin.coroutines.Continuation);
}

-keep,allowoptimization class kotlinx.coroutines.DispatchedTask {
}

-keep,allowoptimization class kotlinx.coroutines.Dispatchers {
    kotlinx.coroutines.MainCoroutineDispatcher getMain();
    kotlinx.coroutines.CoroutineDispatcher getUnconfined();
}

-keep,allowoptimization class kotlinx.coroutines.ExecutorsKt {
    kotlinx.coroutines.CoroutineDispatcher from(java.util.concurrent.Executor);
}

-keep,allowoptimization class kotlinx.coroutines.Job$DefaultImpls {
    void cancel$default(kotlinx.coroutines.Job,java.util.concurrent.CancellationException,int,java.lang.Object);
}

-keep,allowoptimization interface kotlinx.coroutines.Job {
}

-keep,allowoptimization class kotlinx.coroutines.MainCoroutineDispatcher {
}

-keep,allowoptimization class kotlinx.coroutines.TimeoutKt {
    java.lang.Object withTimeout-KLykuaI(long,kotlin.jvm.functions.Function2,kotlin.coroutines.Continuation);
}

-keep,allowoptimization interface kotlinx.coroutines.Waiter {
}

-keep,allowoptimization interface kotlinx.coroutines.flow.Flow {
}

-keep,allowoptimization interface kotlinx.coroutines.flow.SharedFlow {
}

-keep,allowoptimization interface kotlinx.coroutines.flow.StateFlow {
    java.lang.Object getValue();
}

-keep,allowoptimization class kotlinx.coroutines.scheduling.Task {
}
