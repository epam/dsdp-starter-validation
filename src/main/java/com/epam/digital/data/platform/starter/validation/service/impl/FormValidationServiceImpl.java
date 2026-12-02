/*
 * Copyright 2021 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.starter.validation.service.impl;

import static com.epam.digital.data.platform.starter.errorhandling.BaseRestExceptionHandler.TRACE_ID_KEY;

import com.epam.digital.data.platform.integration.formprovider.client.FormValidationClient;
import com.epam.digital.data.platform.integration.formprovider.dto.FormDataValidationDto;
import com.epam.digital.data.platform.integration.formprovider.exception.SubmissionValidationException;
import com.epam.digital.data.platform.starter.validation.dto.FormValidationResponseDto;
import com.epam.digital.data.platform.starter.validation.service.FormValidationService;
import com.epam.digital.data.platform.dgtldcmnt.client.DigitalDocumentServiceV1AlphaRestClient;
import com.epam.digital.data.platform.dgtldcmnt.dto.DocumentReference;
import com.epam.digital.data.platform.integration.formprovider.dto.FormDocumentReference;
import com.epam.digital.data.platform.starter.errorhandling.dto.ErrorDetailDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ErrorsListDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ValidationErrorDto;
import com.epam.digital.data.platform.starter.errorhandling.exception.ValidationException;
import feign.FeignException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.WebUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class FormValidationServiceImpl implements FormValidationService {

  private static final String CSRF_HEADER = "X-XSRF-TOKEN";
  private static final String CSRF_COOKIE = "XSRF-TOKEN";

  private final FormValidationClient client;
  private final DigitalDocumentServiceV1AlphaRestClient documentsClient;

  @Override
  public FormValidationResponseDto validateForm(String formId, FormDataValidationDto formDataValidationDto,
      String rootProcessInstanceId) {
    try {
      var response = client.validateFormData(formId, formDataValidationDto);
      validateDocumentReferences(rootProcessInstanceId, response.documentReferences());
      return FormValidationResponseDto.builder().isValid(true).build();
    } catch (SubmissionValidationException ex) {
      log.trace("Failed to validate form with id={}", formId, ex);
      var errors = ex.getErrors();
      errors.setTraceId(MDC.get(TRACE_ID_KEY));
      return FormValidationResponseDto.builder().isValid(false).error(errors).build();
    }
  }

  private void validateDocumentReferences(String applicationId, List<FormDocumentReference> references) {
    if (references == null || references.isEmpty() || applicationId == null) {
      return;
    }
    try {
      var documents = references.stream()
          .map(reference -> new DocumentReference(reference.id(), reference.checksum()))
          .toList();
      documentsClient.validateReferences(documents, createHttpHeaders(), applicationId);
    } catch (FeignException ex) {
      if (ex.status() == 400 || ex.status() == 403 || ex.status() == 404 || ex.status() == 422) {
        throw invalidSubmission("The form contains invalid document references or fields");
      }
      throw ex;
    }
  }

  private Map<String, String> createHttpHeaders() {
    if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
      return Map.of();
    }

    var request = attributes.getRequest();
    var headers = new HashMap<String, String>();
    var csrfToken = request.getHeader(CSRF_HEADER);
    if (csrfToken != null) {
      headers.put(CSRF_HEADER, csrfToken);
    }
    var csrfCookie = WebUtils.getCookie(request, CSRF_COOKIE);
    if (csrfCookie != null) {
      headers.put(HttpHeaders.COOKIE, CSRF_COOKIE + "=" + csrfCookie.getValue());
    }
    return headers;
  }

  private ValidationException invalidSubmission(String message) {
    return new ValidationException(ValidationErrorDto.builder()
        .code("VALIDATION_ERROR")
        .message(message)
        .messageKey("VALIDATION_ERROR")
        .details(new ErrorsListDto(List.of(new ErrorDetailDto(message, null, null, null, null))))
        .traceId(MDC.get(TRACE_ID_KEY))
        .build());
  }
}
