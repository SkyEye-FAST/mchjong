package top.skyeyefast.mchjong.engine;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks part of the experimental API for mods that add mahjong variants. The API
 * follows MChjong's version and may change in any minor release. CHANGELOG.md
 * records each API change.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR, ElementType.FIELD})
public @interface VariantApi {}
