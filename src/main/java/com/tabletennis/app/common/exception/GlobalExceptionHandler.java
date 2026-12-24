package com.tabletennis.app.common.exception;
import com.tabletennis.app.common.response.ApiResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.dao.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.*;
import java.util.*;
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log=LoggerFactory.getLogger(GlobalExceptionHandler.class);
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse<Void>> api(ApiException e) { return response(e.code,e.getMessage(),null); }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> methodValidation(MethodArgumentNotValidException e) {
        Map<String,String> fieldErrors=new LinkedHashMap<>();
        for(FieldError fe:e.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fe.getField(),fe.getDefaultMessage()!=null?fe.getDefaultMessage():ErrorCode.VALIDATION_ERROR.message);
        }
        return response(ErrorCode.VALIDATION_ERROR,ErrorCode.VALIDATION_ERROR.message,fieldErrors);
    }
    @ExceptionHandler({HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class, ConstraintViolationException.class,
        HandlerMethodValidationException.class, org.springframework.web.bind.MissingServletRequestParameterException.class,
        org.springframework.web.multipart.support.MissingServletRequestPartException.class,
        org.springframework.web.multipart.MultipartException.class})
    public ResponseEntity<ApiResponse<Void>> validation(Exception e) { return response(ErrorCode.VALIDATION_ERROR,ErrorCode.VALIDATION_ERROR.message,null); }
    @ExceptionHandler({DataIntegrityViolationException.class, OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
    public ResponseEntity<ApiResponse<Void>> conflict(Exception e) { return response(ErrorCode.CONFLICT,ErrorCode.CONFLICT.message,null); }
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> forbidden(Exception e) { return response(ErrorCode.FORBIDDEN,ErrorCode.FORBIDDEN.message,null); }
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> unauthorized(Exception e) { return response(ErrorCode.UNAUTHORIZED,ErrorCode.UNAUTHORIZED.message,null); }
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> missing(Exception e) { return response(ErrorCode.NOT_FOUND,ErrorCode.NOT_FOUND.message,null); }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> unexpected(Exception e) { log.error("Unhandled request failure",e); return response(ErrorCode.INTERNAL_ERROR,ErrorCode.INTERNAL_ERROR.message,null); }
    private ResponseEntity<ApiResponse<Void>> response(ErrorCode code,String message,Map<String,String> fieldErrors) {
        return ResponseEntity.status(code.status).body(ApiResponse.fail(code.name(),message,fieldErrors));
    }
}
