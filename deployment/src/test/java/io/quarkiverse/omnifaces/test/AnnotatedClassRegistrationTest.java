package io.quarkiverse.omnifaces.test;

import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.omnifaces.cdi.Eager;

import io.quarkus.omnifaces.runtime.OmniFacesStartup;
import io.quarkus.test.QuarkusExtensionTest;

/**
 * Asserts that classes carrying an OmniFaces bean defining annotation are registered at startup.
 */
public class AnnotatedClassRegistrationTest {

    @Eager
    @ApplicationScoped
    public static class EagerBean {
    }

    @RegisterExtension
    static final QuarkusExtensionTest unitTest = new QuarkusExtensionTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class).addClasses(EagerBean.class));

    @Test
    public void testEagerBeanRegistered() {
        Set<Class<?>> classes = OmniFacesStartup.ANNOTATED_CLASSES.get(Eager.class);
        Assertions.assertNotNull(classes, "@Eager classes must be registered");
        Assertions.assertTrue(classes.contains(EagerBean.class), "EagerBean must be registered, got " + classes);
    }
}
