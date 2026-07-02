package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Configs;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report.Mastersetreport;
import org.apache.xerces.xs.XSAttributeUse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class TransactionConfigurationService {

    @Autowired
    private TransactionConfigurationRepository repository;

    public TransactionConfiguration getConfigurationByFriendlyName(String friendlyName) {
        return repository.findByFriendlyNameAndStatus(friendlyName, "verified")
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Verified configuration not found for friendly name: " + friendlyName));
    }

    public Map<String, Object> searchFinacleData(int page, int size, String search, String status) {
        Map<String, Object> response = new HashMap<>();
        List<TransactionConfiguration> products;
        Pageable paging = PageRequest.of(page, size);
        Page<TransactionConfiguration> pageTuts;

        // Handle search based on the presence of status
        if (status.equals("*")) {
            // If no status is provided, use general search
            pageTuts = repository.getBySearch(paging, search);
        } else if (status.equalsIgnoreCase("verified")) {
            // If status is 'verified', use searchByStatusAndSearch
            pageTuts = repository.searchByStatusAndSearch(paging, search, "verified");
        } else if (status.equalsIgnoreCase("pending")) {
            // If status is 'pending', search in both 'pending_verification' and 'pending_deletion'
            pageTuts = repository.searchByPendingStatusesAndSearch(paging, search);
        } else {
            throw new IllegalArgumentException("Invalid status: " + status);
        }

        // Extract the results from the Page object
        products = pageTuts.getContent();
        response.put("data", products);
        response.put("currentPage", pageTuts.getNumber());
        response.put("totalItems", pageTuts.getTotalElements());
        response.put("totalPages", pageTuts.getTotalPages());

        return response;
    }




    public Map<String, Object> fetchFinacleDataByStatus(int page, int size, String status) {
        Map<String, Object> response = new HashMap<>();
        List<TransactionConfiguration> products;
        Pageable paging = PageRequest.of(page, size);

        Page<TransactionConfiguration> pageTuts;

        if (status.equalsIgnoreCase("*")) {
            // Fetch all records when status is "*"
            pageTuts = repository.findAll(paging);
        } else if (status.equalsIgnoreCase("verified")) {
            pageTuts = repository.findByStatus(paging, "verified");
        } else if (status.equalsIgnoreCase("pending")) {
            pageTuts = repository.findByPendingStatuses(paging); // Fetch both pending statuses
        } else {
            throw new IllegalArgumentException("Invalid status: " + status);
        }

        products = pageTuts.getContent();
        response.put("data", products);
        response.put("currentPage", pageTuts.getNumber());
        response.put("totalItems", pageTuts.getTotalElements());
        response.put("totalPages", pageTuts.getTotalPages());

        return response;
    }


}
