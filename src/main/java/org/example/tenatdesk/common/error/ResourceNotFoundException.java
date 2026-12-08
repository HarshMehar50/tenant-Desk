package org.example.tenatdesk.common.error;

public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(String resource, Object id) {
        super(ErrorCode.RESOURCE_NOT_FOUND, "%s '%s' was not found".formatted(resource, id));
    }
}
