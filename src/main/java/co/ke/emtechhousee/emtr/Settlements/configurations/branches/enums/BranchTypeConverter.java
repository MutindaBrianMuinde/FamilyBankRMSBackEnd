package co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums;

import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class BranchTypeConverter implements Converter<String, BranchType> {

    @Override
    public BranchType convert(String source) {
        if (source == null || source.isBlank()) return null;
        return BranchType.fromValue(source);
    }
}