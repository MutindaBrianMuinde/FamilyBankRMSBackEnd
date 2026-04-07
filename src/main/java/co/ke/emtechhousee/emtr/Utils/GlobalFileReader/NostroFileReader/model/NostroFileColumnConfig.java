package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "nostro_file_column_configs")
public class NostroFileColumnConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String colName;
    private String header;
    private String type; //text, date, number
}
