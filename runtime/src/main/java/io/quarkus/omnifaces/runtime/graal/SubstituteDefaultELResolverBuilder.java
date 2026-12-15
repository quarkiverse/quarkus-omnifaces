package io.quarkus.omnifaces.runtime.graal;

import java.util.function.BooleanSupplier;

import jakarta.el.ELResolver;
import jakarta.faces.context.FacesContext;

import org.apache.myfaces.core.extensions.quarkus.runtime.spi.QuarkusCdiELResolver;
import org.apache.myfaces.el.DefaultELResolverBuilder;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;

/**
 * Replaces {@code DefaultELResolverBuilder.getCDIELResolver}, which calls {@code BeanManager.getELResolver()}. CDI 5
 * (Quarkus 4) removed that method from {@code BeanManager} and moved it to {@code ELAwareBeanManager}, so the native
 * image build fails with "Discovered unresolved method during parsing".
 * <p>
 * On Quarkus, MyFaces uses {@code QuarkusELResolverBuilder}, which already overrides this method to return a
 * {@link QuarkusCdiELResolver}. The substitution returns the same, so behavior does not change.
 * <p>
 * quarkus-primefaces registers the same substitution, and GraalVM aborts the build when two substitutions target one
 * method, so this one only applies when the quarkus-primefaces one is not on the classpath (see
 * {@link QuarkusPrimeFacesSubstitutionAbsent}).
 * <p>
 * Remove it once MyFaces no longer references {@code BeanManager.getELResolver()}.
 */
@TargetClass(value = DefaultELResolverBuilder.class, onlyWith = SubstituteDefaultELResolverBuilder.QuarkusPrimeFacesSubstitutionAbsent.class)
public final class SubstituteDefaultELResolverBuilder {

    @Substitute
    protected ELResolver getCDIELResolver(FacesContext facesContext) {
        return new QuarkusCdiELResolver();
    }

    /**
     * True unless quarkus-primefaces' identical substitution is on the classpath. Checks for that class rather than for
     * PrimeFaces itself: PrimeFaces used without the quarkus-primefaces extension brings no substitution, and this one
     * is then still needed. quarkus-primefaces must not guard its copy against this one, or neither would apply.
     */
    static final class QuarkusPrimeFacesSubstitutionAbsent implements BooleanSupplier {

        static final String QUARKUS_PRIMEFACES_SUBSTITUTION = "io.quarkus.primefaces.runtime.graal.SubstituteDefaultELResolverBuilder";

        @Override
        public boolean getAsBoolean() {
            try {
                Class.forName(QUARKUS_PRIMEFACES_SUBSTITUTION, false,
                        QuarkusPrimeFacesSubstitutionAbsent.class.getClassLoader());
                return false;
            } catch (ClassNotFoundException e) {
                return true;
            }
        }
    }
}
