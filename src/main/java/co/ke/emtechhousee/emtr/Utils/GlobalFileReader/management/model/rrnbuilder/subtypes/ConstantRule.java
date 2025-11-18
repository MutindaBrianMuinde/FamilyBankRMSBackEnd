package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.subtypes;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.Setter;

@Entity
@DiscriminatorValue("constant")
@Getter
@Setter
public class ConstantRule extends ReferenceRule {
    @Column(nullable = false)
    private String value;
}