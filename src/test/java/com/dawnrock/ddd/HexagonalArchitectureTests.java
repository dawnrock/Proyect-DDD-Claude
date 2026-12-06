package com.dawnrock.ddd;

import static com.tngtech.archunit.base.DescribedPredicate.alwaysTrue;
import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.INTERFACES;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.Architectures.onionArchitecture;

import java.util.List;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Arquitectura hexagonal de la fase 2 (#22, Lab 27.10): todas las dependencias apuntan hacia el hexágono. Sustituye a
 * {@code LayeredArchitectureTests}; las reglas de la fase 1 siguen en la rama {@code Monolithic}. Diseño:
 * {@code docs/arquitectura/fase-2-hexagonal.md}.
 */
@AnalyzeClasses(packages = "com.dawnrock.ddd",
                importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTests {

    /** Raíz de {@code adapter.in}: soporte de seguridad compartido por los adaptadores de entrada (ADR 0008). */
    private static final String ADAPTER_IN_SUPPORT = "com.dawnrock.ddd.adapter.in";
    /** Commands, queries, vistas y {@code Caller} de {@code application}; peticiones y respuestas de la API REST (#219). */
    private static final DescribedPredicate<JavaClass> DATA_CARRIERS = describe(
            "commands, queries, views and Caller of application, and requests and responses of the REST API",
            type -> ("com.dawnrock.ddd.application".equals(type.getPackageName())
                    && (endsWithAny(type.getSimpleName(), "Command", "Query", "Summary", "Details")
                    || "Caller".equals(type.getSimpleName())))
                    || ("com.dawnrock.ddd.adapter.in.rest".equals(type.getPackageName())
                    && endsWithAny(type.getSimpleName(), "Request", "Response")));

    /**
     * Los anillos del hexágono: el modelo no depende de nadie, los servicios de dominio solo del modelo, la aplicación
     * del dominio, y cada adaptador del hexágono, nunca de otro adaptador. El soporte de seguridad de la raíz de
     * {@code adapter.in} (que comparten REST y web), {@code config} y la clase de arranque quedan fuera de los anillos: se
     * ignoran las dependencias que salen de ellos y los vigilan otras reglas de esta clase.
     */
    @ArchTest
    static void dependenciesPointTowardsTheHexagon(JavaClasses classes) {
        onionArchitecture()
                .domainModels("..domain.model..")
                .domainServices("..domain.service..")
                .applicationServices("..application..")
                .adapter("cli", "..adapter.in.cli..")
                .adapter("rest", "..adapter.in.rest..")
                .adapter("web", "..adapter.in.web..")
                .adapter("scheduler", "..adapter.in.scheduler..")
                .adapter("persistence", "..adapter.out.persistence..")
                .adapter("event", "..adapter.out.event..")
                .adapter("taxagency", "..adapter.out.taxagency..")
                .adapter("exchangerate", "..adapter.out.exchangerate..")
                .adapter("telegram", "..adapter.out.telegram..")
                .ignoreDependency(resideInAnyPackage(ADAPTER_IN_SUPPORT, "com.dawnrock.ddd.config.."), alwaysTrue())
                .check(classes);
    }

    /** Clases (no interfaces) que implementan un puerto de entrada: un {@code *Commands} o {@code *Queries}. */
    private static final DescribedPredicate<JavaClass> INPUT_PORT_IMPLEMENTATIONS = describe(
            "implementan un puerto de entrada",
            javaClass -> !javaClass.isInterface() && javaClass.getAllRawInterfaces().stream().anyMatch(port ->
                    port.getPackageName().startsWith("com.dawnrock.ddd.application")
                            && (port.getSimpleName().endsWith("Commands") || port.getSimpleName().endsWith("Queries"))));

    /** Donde viven los puertos: los de salida en {@code domain.model}; el de propiedad, en {@code application}. */
    private static final List<String> PORT_PACKAGES =
            List.of("com.dawnrock.ddd.domain.model", "com.dawnrock.ddd.application");

    /**
     * Los adaptadores de salida solo implementan puertos: interfaces de {@code domain.model} o de {@code application}
     * (ADR 0008). Un adaptador que implementara una interfaz propia o de otro sitio no sería intercambiable.
     */
    @ArchTest
    static void outputAdaptersOnlyImplementPortsOfTheHexagon(JavaClasses classes) {
        classes()
                .that().resideInAPackage("..adapter.out..")
                .and().areNotInterfaces()
                .should(implementOnlyPortsOfTheHexagon())
                .check(classes);
    }

    /**
     * #15: los adaptadores de salida conocen {@code application} solo por sus puertos (interfaces), nunca por el servicio
     * ni por sus vistas o commands.
     */
    @ArchTest
    static void outputAdaptersOnlyKnowApplicationThroughItsPorts(JavaClasses classes) {
        noClasses()
                .that().resideInAPackage("..adapter.out..")
                .should().dependOnClassesThat(resideInAPackage("..application..").and(not(INTERFACES)))
                .check(classes);
    }

    /**
     * Los puertos de entrada ({@code *Commands}, {@code *Queries}) son interfaces de {@code application}. El nombre va en
     * un solo predicado: ArchUnit encadena {@code .and()} y {@code .or()} de izquierda a derecha, sin precedencia.
     */
    @ArchTest
    static void inputPortsAreInterfaces(JavaClasses classes) {
        classes()
                .that(simpleNameEndingWith("Commands").or(simpleNameEndingWith("Queries")))
                .and().resideInAPackage("..application..")
                .should().beInterfaces()
                .check(classes);
    }

    /**
     * #16, #19 y #174: los adaptadores de entrada (y cualquiera fuera de {@code application}) usan los puertos de
     * entrada, nunca el servicio que los implementa; solo {@code config} lo construye. Se busca por lo que hace la clase
     * (implementar un puerto de entrada), no por su nombre, para que un servicio nuevo quede cubierto sin tocar la regla.
     */
    @ArchTest
    static void onlyConfigKnowsTheServicesBehindTheInputPorts(JavaClasses classes) {
        noClasses()
                .that().resideOutsideOfPackages("..application..", "..config..")
                .should().dependOnClassesThat(INPUT_PORT_IMPLEMENTATIONS)
                .check(classes);
    }

    /**
     * Los servicios que implementan los puertos de entrada viven en {@code application} y se llaman {@code *Service}.
     * Como ArchUnit falla si la regla no encuentra ninguna clase, también asegura que el predicado de la regla anterior
     * no se ha quedado vacío.
     */
    @ArchTest
    static void inputPortImplementationsAreApplicationServices(JavaClasses classes) {
        classes()
                .that(INPUT_PORT_IMPLEMENTATIONS)
                .should().resideInAPackage("..application..")
                .andShould().haveSimpleNameEndingWith("Service")
                .check(classes);
    }

    /**
     * Solo los adaptadores y {@code config} dependen de Spring web, HTTP, MVC o datos: el hexágono no sabe por qué canal
     * le llegan las peticiones ni dónde se guardan las cuentas.
     */
    @ArchTest
    static void onlyAdaptersAndConfigDependOnSpringWeb(JavaClasses classes) {
        noClasses()
                .that().resideOutsideOfPackages("..adapter..", "com.dawnrock.ddd.config..")
                .should().dependOnClassesThat().resideInAnyPackage("org.springframework.web..", "org.springframework.http..",
                        "org.springframework.ui..", "org.springframework.data..")
                .check(classes);
    }

    /**
     * #20: el núcleo no depende de Spring; lo construye {@code config.DomainConfiguration}. La única excepción
     * justificada es la anotación {@code @EventListener} en {@code application.listener}: los eventos de dominio llegan a
     * los consumidores por el mecanismo de eventos de Spring. Nada más de Spring, tampoco del paquete de eventos.
     */
    @ArchTest
    static void theCoreDoesNotDependOnSpring(JavaClasses classes) {
        CompositeArchRule
                .of(noClasses()
                        .that().resideInAnyPackage("..domain..", "..application..")
                        .and().resideOutsideOfPackage("..application.listener..")
                        .should().dependOnClassesThat().resideInAPackage("org.springframework.."))
                .and(noClasses()
                        .that().resideInAPackage("..application.listener..")
                        .should().dependOnClassesThat(resideInAPackage("org.springframework..")
                                .and(not(equivalentTo(EventListener.class)))))
                .check(classes);
    }

    /**
     * Los objetos de datos fuera del dominio son {@code record} (#219, ADR 0028): los commands, queries, vistas y
     * {@code Caller} de {@code application} y las peticiones y respuestas de la API REST. Un único mecanismo, sin Immutables.
     */
    @ArchTest
    static void dataCarriersAreRecords(JavaClasses classes) {
        classes()
                .that(DATA_CARRIERS)
                .should().beRecords()
                .check(classes);
    }

    /**
     * D1: el dominio solo conoce el JDK (ni Spring ni {@code jakarta}). También rechaza
     * Lombok: cada miembro que genera lleva {@code @lombok.Generated} en el bytecode (ADR 0009 y 0026).
     */
    @ArchTest
    static void theDomainOnlyDependsOnTheJdk(JavaClasses classes) {
        classes()
                .that().resideInAPackage("..domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "com.dawnrock.ddd.domain..")
                .check(classes);
    }

    /** El dominio solo cambia de estado con métodos de negocio: no tiene {@code set*} públicos. */
    @ArchTest
    static void theDomainHasNoPublicSetters(JavaClasses classes) {
        noMethods()
                .that().areDeclaredInClassesThat().resideInAPackage("..domain..")
                .and().arePublic()
                .should().haveNameMatching("set[A-Z].*")
                .check(classes);
    }

    /**
     * ADR 0008: la aplicación decide a qué cuentas accede cada usuario con un {@code Caller} sencillo, sin Spring
     * Security, para que la regla se pruebe sin Spring.
     */
    @ArchTest
    static void theApplicationDoesNotDependOnSpringSecurity(JavaClasses classes) {
        noClasses()
                .that().resideInAPackage("..application..")
                .should().dependOnClassesThat().resideInAPackage("org.springframework.security..")
                .check(classes);
    }

    private static final String PRE_AUTHORIZE = "org.springframework.security.access.prepost.PreAuthorize";
    private static final String POST_AUTHORIZE = "org.springframework.security.access.prepost.PostAuthorize";
    private static final String SECURED = "org.springframework.security.access.annotation.Secured";

    /**
     * ADR 0008: nadie usa la seguridad por métodos. Llevaría la comprobación del propietario al framework y se saltaría
     * el {@code Caller}; Spring Security solo comprueba roles en las URL.
     */
    @ArchTest
    static void nobodyUsesMethodSecurity(JavaClasses classes) {
        CompositeArchRule
                .of(noMethods().should().beAnnotatedWith(PRE_AUTHORIZE)
                        .orShould().beAnnotatedWith(POST_AUTHORIZE)
                        .orShould().beAnnotatedWith(SECURED))
                .and(noClasses().should().beAnnotatedWith(PRE_AUTHORIZE)
                        .orShould().beAnnotatedWith(POST_AUTHORIZE)
                        .orShould().beAnnotatedWith(SECURED))
                .check(classes);
    }

    /**
     * D4: los adaptadores de entrada trabajan con commands y vistas; del dominio solo conocen sus errores, para
     * traducirlos a HTTP o a mensajes: {@code DomainException} y sus subclases, {@code InvalidValueException} y la
     * interfaz {@code Translatable} que comparten (ampliada en #224, ADR 0029). Nunca agregados, entidades ni objetos de
     * valor. Incluye el soporte de seguridad de la raíz de {@code adapter.in}.
     */
    @ArchTest
    static void inputAdaptersOnlyKnowTheDomainErrors(JavaClasses classes) {
        noClasses()
                .that().resideInAPackage("..adapter.in..")
                .should().dependOnClassesThat(resideInAPackage("..domain..").and(not(assignableTo(Translatable.class))))
                .check(classes);
    }

    /**
     * #224, ADR 0029: la API y la web nunca enseñan el {@code getMessage()} de una excepción, que está en español y no
     * se traduce; lo traduce {@code ErrorMessages}. Única excepción: {@code ApiSecurityConfig}, que lo pasa a otra
     * excepción al envolverla y no se lo enseña a nadie.
     */
    @ArchTest
    static void webAndApiNeverShowAnExceptionMessage(JavaClasses classes) {
        noClasses()
                .that().resideInAnyPackage("..adapter.in.web..", "..adapter.in.rest..")
                .and().doNotHaveSimpleName("ApiSecurityConfig")
                .should().callMethodWhere(target(name("getMessage"))
                        .and(target(owner(assignableTo(Throwable.class)))))
                .because("el texto de un error para el usuario lo traduce ErrorMessages (ADR 0029)")
                .check(classes);
    }

    /**
     * #15, #17 y #20: los adaptadores de salida solo los conoce su propio paquete. Cubre lo que la cebolla no ve: el
     * soporte de seguridad, {@code config} (que los recibe por sus puertos) y la clase de arranque.
     */
    @ArchTest
    static void onlyAdapterOutKnowsTheOutputAdapters(JavaClasses classes) {
        noClasses()
                .that().resideOutsideOfPackage("..adapter.out..")
                .should().dependOnClassesThat().resideInAPackage("..adapter.out..")
                .check(classes);
    }

    /**
     * Nadie fuera de {@code adapter.in} depende de los adaptadores de entrada ni de su soporte de seguridad: ni el
     * hexágono, ni los adaptadores de salida, ni {@code config}. Cubre lo que la cebolla no ve en su raíz.
     */
    @ArchTest
    static void nobodyOutsideAdapterInDependsOnAdapterIn(JavaClasses classes) {
        noClasses()
                .that().resideOutsideOfPackage("..adapter.in..")
                .should().dependOnClassesThat().resideInAPackage("..adapter.in..")
                .check(classes);
    }

    /** El soporte de seguridad de la raíz de {@code adapter.in} es común: no conoce a ningún adaptador de entrada. */
    @ArchTest
    static void theAdapterInSupportDoesNotKnowTheAdapters(JavaClasses classes) {
        noClasses()
                .that().resideInAPackage(ADAPTER_IN_SUPPORT)
                .should().dependOnClassesThat()
                .resideInAnyPackage("..adapter.in.cli..", "..adapter.in.rest..", "..adapter.in.web..",
                        "..adapter.in.scheduler..")
                .check(classes);
    }

    /**
     * #150: solo los adaptadores de persistencia reconstruyen agregados guardados. {@code reconstitute(...)} se salta las
     * reglas de apertura y no registra eventos, así que un caso de uso o un adaptador de entrada que la usara podría
     * fabricar cuentas o clientes sin pasar por el dominio.
     */
    @ArchTest
    static void onlyPersistenceReconstitutesAggregates(JavaClasses classes) {
        noClasses()
                .that().resideOutsideOfPackages("..domain.model..", "..adapter.out.persistence..")
                .should().callMethodWhere(describe("reconstitute(...) de un agregado",
                        call -> call.getName().equals("reconstitute")
                                && call.getTargetOwner().getPackageName().startsWith("com.dawnrock.ddd.domain.model")))
                .check(classes);
    }

    /**
     * #165, ADR 0021: solo el adaptador de eventos publica en el bus de eventos de Spring. Así los eventos de dominio
     * llegan a los consumidores únicamente a través del outbox, guardados con su agregado.
     */
    @ArchTest
    static void onlyTheEventAdapterPublishesToSpring(JavaClasses classes) {
        noClasses()
                .that().resideOutsideOfPackage("..adapter.out.event..")
                .should().dependOnClassesThat().areAssignableTo(ApplicationEventPublisher.class)
                .check(classes);
    }

    /** #20: {@code config} construye el núcleo y nadie depende de ella. */
    @ArchTest
    static void nobodyDependsOnConfig(JavaClasses classes) {
        noClasses()
                .that().resideOutsideOfPackage("com.dawnrock.ddd.config..")
                .should().dependOnClassesThat().resideInAPackage("com.dawnrock.ddd.config..")
                .check(classes);
    }

    /**
     * Toda clase pertenece al hexágono, a un adaptador o a {@code config}: un paquete nuevo fuera de ellos quedaría sin
     * vigilar. La única excepción es la clase de arranque.
     */
    @ArchTest
    static void everyClassBelongsToTheHexagonOrAnAdapter(JavaClasses classes) {
        classes()
                .that().resideOutsideOfPackages("..domain..", "..application..", "..adapter..", "com.dawnrock.ddd.config..")
                .should().haveFullyQualifiedName(DddLabApplication.class.getName())
                .check(classes);
    }

    private static ArchCondition<JavaClass> implementOnlyPortsOfTheHexagon() {
        return new ArchCondition<>("implement only ports of the hexagon") {
            @Override
            public void check(JavaClass adapter, ConditionEvents events) {
                adapter.getRawInterfaces().stream()
                        .filter(port -> !port.isInterface() || !PORT_PACKAGES.contains(port.getPackageName()))
                        .forEach(other -> events.add(SimpleConditionEvent.violated(adapter,
                                "%s implementa %s, que no es un puerto del hexágono".formatted(adapter.getName(), other.getName()))));
            }
        };
    }

    private static boolean endsWithAny(String name, String... suffixes) {
        return List.of(suffixes).stream().anyMatch(name::endsWith);
    }
}
