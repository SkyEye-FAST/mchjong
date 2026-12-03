package top.skyeyefast.mchjong.variant;

import java.util.Comparator;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.function.Consumer;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;

/** Loads variant providers in presentation order before the registries freeze. */
public final class VariantModules {
    private VariantModules() {}

    public static void registerCommon() {
        register(VariantModule.class, VariantModule::register);
        LoggerFactory.getLogger("mchjong").info("Registered mahjong variants: {}", MahjongVariant.values());
    }

    public static <T> void register(Class<T> service, Consumer<T> register) {
        Comparator<ServiceLoader.Provider<T>> order = Comparator
            .comparing((ServiceLoader.Provider<T> provider) -> !provider.type().getName().startsWith("top.skyeyefast.mchjong."))
            .thenComparing(provider -> provider.type().getName());
        for (var provider : ServiceLoader.load(service, service.getClassLoader()).stream().sorted(order).toList()) {
            try {
                register.accept(provider.get());
            } catch (RuntimeException | Error failure) {
                throw new ServiceConfigurationError("Cannot register mahjong variant provider " + provider.type().getName(), failure);
            }
        }
    }
}
