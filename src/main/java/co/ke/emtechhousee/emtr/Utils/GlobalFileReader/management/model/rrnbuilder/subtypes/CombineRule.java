package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.subtypes;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@DiscriminatorValue("combine")
@Getter
@Setter
public class CombineRule extends ReferenceRule {
    @ElementCollection
    @CollectionTable(name = "combine_rule_columns", joinColumns = @JoinColumn(name = "rule_id"))
    @Column(name = "col_index")
    private List<Integer> cols = new ArrayList<>();

    private String separator = "";
    private String prefix;
    private String suffix;
}
