package io.quarkiverse.omnifaces.deployment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.spi.InjectionPoint;

import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.AnnotationValue;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.ClassType;
import org.jboss.jandex.DotName;
import org.jboss.jandex.Type;
import org.jboss.logging.Logger;
import org.omnifaces.cdi.ContextParam;
import org.omnifaces.cdi.Cookie;
import org.omnifaces.cdi.Eager;
import org.omnifaces.cdi.GraphicImageBean;
import org.omnifaces.cdi.Param;
import org.omnifaces.cdi.PostScriptParam;
import org.omnifaces.cdi.Push;
import org.omnifaces.cdi.Startup;
import org.omnifaces.cdi.ViewScoped;
import org.omnifaces.cdi.converter.ConverterManager;
import org.omnifaces.cdi.eager.EagerBeansRepository;
import org.omnifaces.cdi.push.PushContextProducer;
import org.omnifaces.cdi.push.SocketChannelManager;
import org.omnifaces.cdi.push.SseChannelManager;
import org.omnifaces.cdi.push.SseSessionManager;
import org.omnifaces.cdi.push.SseUserManager;
import org.omnifaces.cdi.validator.ValidatorManager;
import org.omnifaces.cdi.viewscope.ViewScopeManager;
import org.omnifaces.cdi.viewscope.ViewScopeStorageInSession;
import org.omnifaces.config.FacesConfigXml;
import org.omnifaces.config.WebXml;
import org.omnifaces.resourcehandler.CombinedResourceHandler;
import org.omnifaces.resourcehandler.WebAppManifest;
import org.omnifaces.security.AnonymousTagHandler;
import org.omnifaces.security.AuthenticatedTagHandler;
import org.omnifaces.security.AuthorizeTagHandler;

import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.arc.deployment.AnnotationsTransformerBuildItem;
import io.quarkus.arc.deployment.BeanDefiningAnnotationBuildItem;
import io.quarkus.arc.deployment.BeanDiscoveryFinishedBuildItem;
import io.quarkus.arc.deployment.ContextRegistrationPhaseBuildItem;
import io.quarkus.arc.deployment.ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem;
import io.quarkus.arc.deployment.CustomScopeBuildItem;
import io.quarkus.arc.deployment.ExcludedTypeBuildItem;
import io.quarkus.arc.deployment.KnownCompatibleBeanArchiveBuildItem;
import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.arc.processor.AnnotationsTransformer;
import io.quarkus.arc.processor.InjectionPointInfo;
import io.quarkus.arc.runtime.BeanContainer;
import io.quarkus.core.Phase;
import io.quarkus.core.deployment.service.ServiceRegistrar;
import io.quarkus.deployment.IsDevelopment;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.AdditionalApplicationArchiveMarkerBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.NativeImageFeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBundleBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.info.deployment.spi.InfoBuildTimeContributorBuildItem;
import io.quarkus.omnifaces.runtime.*;
import io.quarkus.omnifaces.runtime.scopes.OmniFacesQuarkusViewScope;
import io.quarkus.undertow.deployment.ServletInitParamBuildItem;

class OmnifacesProcessor {

    private static final Logger LOGGER = Logger.getLogger("OmniFaces");
    private static final String FEATURE = "omnifaces";

    static final DotName OMNIFACES_STARTUP = DotName.createSimple(Startup.class.getName());
    static final DotName OMNIFACES_EAGER = DotName.createSimple(Eager.class.getName());
    static final DotName OMNIFACES_PARAM = DotName.createSimple(Param.class.getName());
    static final DotName INJECTION_POINT = DotName.createSimple(InjectionPoint.class.getName());

    private static final Class<?>[] BEAN_CLASSES = {
            ConverterManager.class,
            EagerBeansRepository.class,
            PushContextProducer.class,
            SecurityContextImpl.class,
            SocketChannelManager.ViewScope.class,
            SocketChannelManager.class,
            SseChannelManager.ViewScope.class,
            SseChannelManager.class,
            SseSessionManager.class,
            SseUserManager.class,
            ValidatorManager.class,
            ViewScopeManager.class,
            ViewScopeStorageInSession.ActiveBeanStorages.class
    };

    private static final String[] BEAN_DEFINING_ANNOTATION_CLASSES = {
            ContextParam.class.getName(),
            Cookie.class.getName(),
            Eager.class.getName(),
            GraphicImageBean.class.getName(),
            Param.class.getName(),
            PostScriptParam.class.getName(),
            Push.class.getName(),
            Startup.class.getName()
    };

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    NativeImageFeatureBuildItem nativeImageFeature() {
        return new NativeImageFeatureBuildItem(OmniFacesFeature.class);
    }

    @BuildStep
    void buildCdiBeans(BuildProducer<AdditionalBeanBuildItem> additionalBean,
            BuildProducer<BeanDefiningAnnotationBuildItem> beanDefiningAnnotation) {
        for (Class<?> clazz : BEAN_CLASSES) {
            additionalBean.produce(AdditionalBeanBuildItem.unremovableOf(clazz));
        }

        for (String clazz : BEAN_DEFINING_ANNOTATION_CLASSES) {
            beanDefiningAnnotation.produce(new BeanDefiningAnnotationBuildItem(DotName.createSimple(clazz)));
        }
    }

    @BuildStep
    ContextConfiguratorBuildItem registerViewScopeContext(ContextRegistrationPhaseBuildItem phase) {
        return new ContextConfiguratorBuildItem(
                phase.getContext().configure(ViewScoped.class).normal()
                        .contextClass(OmniFacesQuarkusViewScope.class));
    }

    @BuildStep
    CustomScopeBuildItem viewScoped() {
        return new CustomScopeBuildItem(DotName.createSimple(ViewScoped.class.getName()));
    }

    @BuildStep
    void produceApplicationArchiveMarker(
            BuildProducer<AdditionalApplicationArchiveMarkerBuildItem> additionalArchiveMarkers) {
        additionalArchiveMarkers.produce(new AdditionalApplicationArchiveMarkerBuildItem("org/omnifaces/component"));
    }

    @BuildStep
    void produceNativeResources(BuildProducer<NativeImageResourceBuildItem> nativeImageResourceProducer) {
        nativeImageResourceProducer
                .produce(new NativeImageResourceBuildItem("META-INF/maven/org.omnifaces/omnifaces/pom.properties"));
    }

    @BuildStep
    void produceKnownCompatible(BuildProducer<KnownCompatibleBeanArchiveBuildItem> knownCompatibleProducer) {
        // GitHub #62: bean discovery mode in beans.xml
        knownCompatibleProducer.produce(KnownCompatibleBeanArchiveBuildItem.builder("org.omnifaces", "omnifaces")
                .addReason(KnownCompatibleBeanArchiveBuildItem.Reason.BEANS_XML_ALL).build());
    }

    /**
     * Faces 5 made {@link jakarta.faces.event.NamedEvent} a CDI stereotype, so ArC would discover the OmniFaces component
     * system events as beans and fail to resolve their {@code UIComponent} constructor parameter. Faces instantiates
     * events itself, never through CDI.
     */
    @BuildStep
    ExcludedTypeBuildItem excludeEventsFromBeanDiscovery() {
        return new ExcludedTypeBuildItem("org.omnifaces.event.**");
    }

    @BuildStep
    void buildAnnotationProviderIntegration(ServiceRegistrar reg, CombinedIndexBuildItem combinedIndex) {
        Map<String, List<String>> classNamesByAnnotation = new LinkedHashMap<>();
        for (String clazz : BEAN_DEFINING_ANNOTATION_CLASSES) {
            combinedIndex.getIndex()
                    .getAnnotations(DotName.createSimple(clazz))
                    .forEach(annotation -> {
                        if (annotation.target().kind() == AnnotationTarget.Kind.CLASS) {
                            classNamesByAnnotation.computeIfAbsent(annotation.name().toString(), $ -> new ArrayList<>())
                                    .add(annotation.target().asClass().name().toString());
                        }
                    });
        }
        if (classNamesByAnnotation.isEmpty()) {
            return;
        }
        Map<String, List<String>> captured = new LinkedHashMap<>();
        classNamesByAnnotation.forEach((annotation, classNames) -> captured.put(annotation, List.copyOf(classNames)));
        Map<String, List<String>> annotatedClasses = Map.copyOf(captured);
        reg.forService("io.quarkiverse.omnifaces.annotated-classes")
                .atPhase(Phase.STATIC_INIT)
                .before(BeanContainer.class)
                .onStart(ctx -> OmniFacesStartup.registerAnnotatedClasses(annotatedClasses));
    }

    /**
     * Activates the OmniFaces push endpoints used by {@link Push} injection points. OmniFaces registers the endpoints
     * while the servlet container deploys, which needs the bean container, so activation must run before it.
     */
    @BuildStep
    void activatePush(ServiceRegistrar reg, CombinedIndexBuildItem combinedIndex) {
        Set<String> collected = new LinkedHashSet<>();
        combinedIndex.getIndex()
                .getAnnotations(DotName.createSimple(Push.class.getName()))
                .forEach(annotation -> {
                    AnnotationValue type = annotation.value("type");
                    collected.add(type == null ? Push.Type.SOCKET.name() : type.asEnum());
                });
        if (collected.isEmpty()) {
            return;
        }
        Set<String> types = Set.copyOf(collected);
        reg.forService("io.quarkiverse.omnifaces.push-activation")
                .atPhase(Phase.STATIC_INIT)
                .before(BeanContainer.class)
                .onStart(ctx -> OmniFacesStartup.activatePush(types));
    }

    @BuildStep
    void registerForReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass,
            CombinedIndexBuildItem combinedIndex) {

        final List<String> classNames = new ArrayList<>();
        // All EL functions
        classNames.addAll(collectClassesInPackage(combinedIndex, "org.omnifaces.el.functions"));
        // All utilities
        classNames.addAll(collectClassesInPackage(combinedIndex, "org.omnifaces.util"));
        // socket
        classNames.add(org.omnifaces.cdi.push.SocketEndpoint.class.getName());

        reflectiveClass.produce(
                ReflectiveClassBuildItem.builder(classNames.toArray(new String[0])).methods(true).serialization(true).build());
    }

    /**
     * {@link org.omnifaces.filter.CompressedResponseFilter} creates the output stream of the accepted encoding by reflection.
     */
    @BuildStep
    ReflectiveClassBuildItem registerCompressedOutputStreamsForReflection() {
        return ReflectiveClassBuildItem.builder(GZIPOutputStream.class, DeflaterOutputStream.class).constructors().build();
    }

    @BuildStep
    void registerSecurityTaglibForReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass) {
        final List<String> classes = new ArrayList<>();

        classes.add(AnonymousTagHandler.class.getName());
        classes.add(AuthenticatedTagHandler.class.getName());
        classes.add(AuthorizeTagHandler.class.getName());

        reflectiveClass.produce(ReflectiveClassBuildItem.builder(classes.toArray(new String[0]))
                .constructors()
                .methods()
                .fields()
                .serialization()
                .build());
    }

    @BuildStep
    void registerUnremovableBeans(BuildProducer<UnremovableBeanBuildItem> unremovableBeans) {
        // makes WebManifest beans unremovable, users still have to make them beans
        // https://github.com/quarkiverse/quarkus-omnifaces/issues/72
        unremovableBeans.produce(UnremovableBeanBuildItem.beanTypes(WebAppManifest.class));

        // https://github.com/omnifaces/omnifaces/issues/916
        unremovableBeans.produce(UnremovableBeanBuildItem.beanTypes(FacesConfigXml.class));
        unremovableBeans.produce(UnremovableBeanBuildItem.beanTypes(WebXml.class));
    }

    @BuildStep
    void substrateResourceBuildItems(BuildProducer<NativeImageResourceBuildItem> nativeImageResourceProducer,
            BuildProducer<NativeImageResourceBundleBuildItem> resourceBundleBuildItem) {
        nativeImageResourceProducer.produce(new NativeImageResourceBuildItem(
                "META-INF/omnifaces.taglib.xml",
                "META-INF/omnifaces-functions.taglib.xml",
                "META-INF/omnifaces-ui.taglib.xml",
                "META-INF/omnifaces-security.taglib.xml",
                "META-INF/web-fragment.xml",
                "META-INF/faces-config.xml",
                "META-INF/web.xml",
                "org/omnifaces/messages.properties",
                "META-INF/rsc/myfaces-dev-error-include.xml",
                "META-INF/services/jakarta.servlet.ServletContainerInitializer",
                "META-INF/maven/org.omnifaces/omnifaces/pom.properties"));

        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("org.omnifaces.messages"));
    }

    /**
     * Builds development-specific initialization parameters.
     * This method is only executed in development mode.
     *
     * @param initParam The producer for servlet initialization parameters
     */
    @BuildStep(onlyIf = IsDevelopment.class)
    void buildDevelopmentInitParams(BuildProducer<ServletInitParamBuildItem> initParam) {
        // Disables combined resource handler in dev mode
        initParam.produce(new ServletInitParamBuildItem(CombinedResourceHandler.PARAM_NAME_DISABLED, "true"));
    }

    /**
     * Replaces {@link org.omnifaces.cdi.Eager} and {@link org.omnifaces.cdi.Startup} with the Quarkus equivalent
     * annotations for {@link jakarta.enterprise.context.ApplicationScoped} and {@link io.quarkus.runtime.Startup}.
     */
    @BuildStep
    AnnotationsTransformerBuildItem transformBeanScope() {

        return new AnnotationsTransformerBuildItem(new AnnotationsTransformer() {
            @Override
            public boolean appliesTo(AnnotationTarget.Kind kind) {
                return kind == org.jboss.jandex.AnnotationTarget.Kind.CLASS;
            }

            @Override
            public void transform(AnnotationsTransformer.TransformationContext ctx) {

                if (ctx.isClass()) {
                    final ClassInfo clazz = ctx.getTarget().asClass();
                    final boolean startup = clazz.declaredAnnotation(OMNIFACES_STARTUP) != null;
                    if (startup) {
                        LOGGER.debugf("OmniFaces found @%s annotations on a class %s - adding @ApplicationScoped",
                                OMNIFACES_STARTUP, ctx.getTarget());
                        ctx.transform().add(ApplicationScoped.class).done();
                    }
                    if (startup || isApplicationEager(clazz.declaredAnnotation(OMNIFACES_EAGER))) {
                        LOGGER.debugf("OmniFaces found @Eager annotations on a class %s - adding @io.quarkus.runtime.Startup",
                                ctx.getTarget());
                        ctx.transform().add(io.quarkus.runtime.Startup.class).done();
                    }
                }
            }
        });
    }

    /**
     * An OmniFaces {@code @Eager} without {@code requestURI} or {@code viewId} means "create at application start".
     * With either set, OmniFaces creates the bean itself when the matching request or view arrives, so it must not
     * be started at boot (a request or view scoped bean has no active context then).
     */
    static boolean isApplicationEager(AnnotationInstance eager) {
        if (eager == null) {
            return false;
        }
        AnnotationValue requestURI = eager.value("requestURI");
        AnnotationValue viewId = eager.value("viewId");
        return (requestURI == null || requestURI.asString().isEmpty())
                && (viewId == null || viewId.asString().isEmpty());
    }

    /**
     * Inspects injection points for @Param annotations and creates synthetic beans for each required type.
     * <p>
     * This method performs the following steps:
     * 1. Iterates through all injection points to find those annotated with @Param.
     * 2. Collects the required types for these injection points.
     * 3. For each required type, creates and registers a synthetic bean.
     *
     * @param beanDiscoveryFinishedBuildItem Contains information about discovered beans and injection points.
     * @param syntheticBeanBuildItemBuildProducer Producer for creating synthetic beans.
     */
    @BuildStep
    public void inspectInjectionPoints(BeanDiscoveryFinishedBuildItem beanDiscoveryFinishedBuildItem,
            BuildProducer<SyntheticBeanBuildItem> syntheticBeanBuildItemBuildProducer) {
        // go through all injection points, look for those with @Param, store required types
        Set<Type> requiredParamTypes = new HashSet<>();
        for (InjectionPointInfo ipInfo : beanDiscoveryFinishedBuildItem.getInjectionPoints()) {
            if (ipInfo.getRequiredQualifier(OMNIFACES_PARAM) != null) {
                requiredParamTypes.add(ipInfo.getRequiredType());
            }
        }

        // for each required type, register a synthetic bean
        for (Type requiredType : requiredParamTypes) {
            SyntheticBeanBuildItem synthBean = SyntheticBeanBuildItem.configure(DotName.createSimple(Object.class))
                    .scope(Dependent.class)
                    .addType(requiredType)
                    .addQualifier(Param.class)
                    .unremovable()
                    .addInjectionPoint(ClassType.create(INJECTION_POINT))
                    .creator(ParamBeanCreator.class)
                    .done();
            syntheticBeanBuildItemBuildProducer.produce(synthBean);
        }
    }

    @BuildStep
    InfoBuildTimeContributorBuildItem produceInformation() {
        return new InfoBuildTimeContributorBuildItem(new FacesInfoContributor());
    }

    public List<String> collectClassesInPackage(CombinedIndexBuildItem combinedIndex, String packageName) {
        final List<String> classes = new ArrayList<>();
        final List<DotName> packages = new ArrayList<>(combinedIndex.getIndex().getSubpackages(packageName));
        packages.add(DotName.createSimple(packageName));
        for (DotName aPackage : packages) {
            final List<String> packageClasses = combinedIndex.getIndex()
                    .getClassesInPackage(aPackage)
                    .stream()
                    .map(ClassInfo::toString)
                    .toList();
            classes.addAll(packageClasses);
        }
        return classes;
    }
}
