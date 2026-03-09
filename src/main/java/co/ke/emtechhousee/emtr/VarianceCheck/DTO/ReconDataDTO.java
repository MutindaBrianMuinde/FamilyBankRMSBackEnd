package co.ke.emtechhousee.emtr.VarianceCheck.DTO;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.nostro.NostroStmtReaderOutput;

import java.util.Map;
import java.util.Optional;

public record ReconDataDTO(Map<Long, ReconData> reconDataMap,
                           Optional<NostroStmtReaderOutput> nostroStmtReaderOutput
) { }
