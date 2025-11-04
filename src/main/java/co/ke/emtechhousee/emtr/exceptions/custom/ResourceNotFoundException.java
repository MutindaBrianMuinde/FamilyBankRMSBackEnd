package co.ke.emtechhousee.emtr.exceptions.custom;

import org.springframework.http.HttpStatus;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;

public class ResourceNotFoundException extends ApiException {
    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message, "RESOURCE_NOT_FOUND");
    }
}