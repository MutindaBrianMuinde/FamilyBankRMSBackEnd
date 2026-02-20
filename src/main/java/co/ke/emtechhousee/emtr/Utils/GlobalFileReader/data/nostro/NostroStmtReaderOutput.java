package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.nostro;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record NostroStmtReaderOutput(Set<String> accountsWithoutFiles,
                                     Map<String, List<Integer>> missingFileSqNumbers,
                                     Map<String, Map<Integer, List<String>>> duplicateFileSqNumbers,
                                     Map<Long, List<TransactionRecord>> destTransactionsByGl,
                                     Map<Long, Balances> balancesByGl
) { }
