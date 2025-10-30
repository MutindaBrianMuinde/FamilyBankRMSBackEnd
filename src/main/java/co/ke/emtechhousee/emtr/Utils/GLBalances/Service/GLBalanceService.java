package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;


import co.ke.emtechhousee.emtr.Utils.GLBalances.Data.GLBalancesResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class GLBalanceService {
    private final GLBalanceRepository glBalanceRepository;

    public GLBalance createGlBalanceRecord(GLBalance glBalance){
        AtomicReference<GLBalance> response = new AtomicReference<>();
        glBalanceRepository.findByReconDateAndGlAccount(glBalance.getReconDate(), glBalance.getGlAccount()).ifPresentOrElse(response::set, () -> {
            AtomicReference<GLBalance> myBalance = new AtomicReference<>(glBalance);
            myBalance.set(glBalanceRepository.save(myBalance.get()));

            response.set(myBalance.get());
        });

        return response.get();
    }

    public GLBalance updateGlBalanceRecord(GLBalance glBalance){
        AtomicReference<GLBalance> response = new AtomicReference<>();
        Optional<GLBalance> exists = glBalanceRepository.findByReconDateAndGlAccount(glBalance.getReconDate(), glBalance.getGlAccount());

        if (exists.isPresent()) {
            if (exists.get().getId() == glBalance.getId()) {
                glBalanceRepository.save(glBalance);
            }
        }
        return null;
    }

    public GLBalancesResponse fetchAllBalances(){
        AtomicReference<GLBalancesResponse> response = new AtomicReference<>();
        List<GLBalance> balances = glBalanceRepository.findAll();

        if(!balances.isEmpty()){
            response.set(GLBalancesResponse.builder().message("Records Found").status(HttpStatus.OK.value()).data(balances).build());
        }else {
            response.set(GLBalancesResponse.builder().message("Records Not Found").status(HttpStatus.NOT_FOUND.value()).build());
        }

        return response.get();
    }

    public GLBalancesResponse fetchAllBalancesByReconType(String reconType){
        AtomicReference<GLBalancesResponse> response = new AtomicReference<>();
        List<GLBalance> balances = glBalanceRepository.findAllByReconType(reconType);

        if(!balances.isEmpty()){
            response.set(GLBalancesResponse.builder().message("Records Found").status(HttpStatus.OK.value()).data(balances).build());
        }else {
            response.set(GLBalancesResponse.builder().message("Records Not Found").status(HttpStatus.NOT_FOUND.value()).build());
        }

        return response.get();
    }

    public GLBalancesResponse fetchAllBalancesByReconTypeAndReconDate(String reconType, String reconDate){
        AtomicReference<GLBalancesResponse> response = new AtomicReference<>();
        List<GLBalance> balances = glBalanceRepository.fetchByReconDateAndReconType(reconDate, reconType);

        if(!balances.isEmpty()){
            response.set(GLBalancesResponse.builder().message("Records Found").status(HttpStatus.OK.value()).data(balances).build());
        }else {
            response.set(GLBalancesResponse.builder().message("Records Not Found").status(HttpStatus.NOT_FOUND.value()).build());
        }

        return response.get();
    }

    public GLBalance updateGlBalanceRecord1(GLBalance glBalance){
        AtomicReference<GLBalance> response = new AtomicReference<>();
        Optional<GLBalance> exists = glBalanceRepository.findByReconDateAndGlAccount(glBalance.getReconDate(), glBalance.getGlAccount());

        if (exists.isPresent()) {
            if (exists.get().getId() == glBalance.getId()) {
                glBalanceRepository.save(glBalance);
            }
        }
        return null;
    }

}
