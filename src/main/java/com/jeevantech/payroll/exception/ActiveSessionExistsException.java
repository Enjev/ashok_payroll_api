package com.jeevantech.payroll.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class ActiveSessionExistsException extends RuntimeException {
    
    public ActiveSessionExistsException(String message) {
        super(message);
    }
}
