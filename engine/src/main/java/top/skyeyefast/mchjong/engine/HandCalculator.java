package top.skyeyefast.mchjong.engine;

import java.util.List;

public interface HandCalculator {
    enum FixedRules { MCR, ZUNG_JUNG }
    record Preset(String id, String translationKey, Object rules) {}

    MahjongVariant variant();
    List<Preset> presets();
    CalculatorSetup setup(Object rules);
    CalculatorResult evaluate(CalculatorInput input);
}
