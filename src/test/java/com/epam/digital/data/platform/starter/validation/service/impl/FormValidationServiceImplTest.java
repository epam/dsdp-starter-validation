/*
 * Copyright 2024 EPAM Systems.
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
import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.epam.digital.data.platform.integration.formprovider.client.FormValidationClient;
import com.epam.digital.data.platform.integration.formprovider.dto.FormDataValidationDto;
import com.epam.digital.data.platform.integration.formprovider.dto.FormDataValidationResponseDto;
import com.epam.digital.data.platform.integration.formprovider.exception.SubmissionValidationException;
import com.epam.digital.data.platform.starter.errorhandling.dto.ErrorDetailDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ErrorsListDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ValidationErrorDto;
import com.epam.digital.data.platform.dgtldcmnt.client.DigitalDocumentServiceV1AlphaRestClient;
import com.epam.digital.data.platform.dgtldcmnt.dto.DocumentReference;
import com.epam.digital.data.platform.integration.formprovider.dto.FormDocumentReference;
import com.epam.digital.data.platform.starter.errorhandling.exception.ValidationException;
import feign.FeignException;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@ExtendWith(MockitoExtension.class)
public class FormValidationServiceImplTest {

  @Mock
  private FormValidationClient client;
  @Mock
  private DigitalDocumentServiceV1AlphaRestClient documentsClient;
  @InjectMocks
  private FormValidationServiceImpl formValidationService;

  @Test
  public void testFormDataValidationWithInvalidData() {
    var message = "ValidationError";
    var errorDetailDto = new ErrorDetailDto(message, "messageKey",
        Map.of("parameter", "messageParam"), "name", "123");
    var errorListDto = new ErrorsListDto(List.of(errorDetailDto));
    var validationErrorDto = ValidationErrorDto.builder()
        .traceId("traceId")
        .code("VALIDATION_ERROR")
        .message(message)
        .details(errorListDto)
        .build();
    var formId = "testFormId";
    var formDataValidationDto = FormDataValidationDto.builder().data(new LinkedHashMap<>()).build();
    doThrow(new SubmissionValidationException(validationErrorDto)).when(client)
        .validateFormData(eq(formId), any());

    var formValidationResponseDto = formValidationService.validateForm(formId,
        formDataValidationDto, null);

    assertThat(formValidationResponseDto).isNotNull();
    assertThat(formValidationResponseDto.isValid()).isFalse();
    assertThat(formValidationResponseDto.getError()).isNotNull();
    assertThat(formValidationResponseDto.getError()).isEqualTo(validationErrorDto);
  }

  @Test
  public void testFormDataValidationWithInvalidMultipleData() {
    var messageParams = Map.of("parameter", "messageParam");
    var formErrorDetailDto = new ErrorDetailDto("ValidationError2", "messageKey", messageParams,
        "name", "321");
    var formErrorDetailDto2 = new ErrorDetailDto("ValidationError3", "messageKey", messageParams,
        "fileName", "543");
    var formId = "testFormId";
    var formDataValidationDto = FormDataValidationDto.builder().data(new LinkedHashMap<>()).build();

    var errorListDto = new ErrorsListDto(List.of(formErrorDetailDto, formErrorDetailDto2));
    var validationErrorDto = ValidationErrorDto.builder()
        .traceId("traceId")
        .code("FORM_VALIDATION_ERROR")
        .message("message")
        .details(errorListDto)
        .build();
    doThrow(new SubmissionValidationException(validationErrorDto)).when(client)
        .validateFormData(eq(formId), any());

    var formValidationResponseDto = formValidationService.validateForm(formId,
        formDataValidationDto, null);

    assertThat(formValidationResponseDto).isNotNull();
    assertThat(formValidationResponseDto.isValid()).isFalse();
    assertThat(formValidationResponseDto.getError()).isNotNull();
    assertThat(formValidationResponseDto.getError()).isEqualTo(validationErrorDto);
  }

  @Test
  public void happyPath() {
    var request = FormDataValidationDto.builder().data(new LinkedHashMap<>()).build();
    doReturn(new FormDataValidationResponseDto(Map.of(), List.of()))
        .when(client).validateFormData("formId", request);
    var formValidationResponseDto = formValidationService.validateForm("formId", request, "app");

    assertThat(formValidationResponseDto.isValid()).isTrue();
    verifyNoInteractions(documentsClient);
  }

  @Test
  void validate_shouldAcceptLegacyResponseWithoutDocumentReferences() {
    var request = FormDataValidationDto.builder().data(new LinkedHashMap<>()).build();
    doReturn(new FormDataValidationResponseDto(Map.of(), null))
        .when(client).validateFormData("form", request);

    assertThat(formValidationService.validateForm("form", request, "app").isValid()).isTrue();
    verifyNoInteractions(documentsClient);
  }

  @Test
  void validate_shouldCheckReferencesForAValidSubmission() {
    var extraction = List.of(new FormDocumentReference("document", "checksum"));

    var request = FormDataValidationDto.builder()
        .data(new LinkedHashMap<>(Map.of("carryOver", "original")))
        .processInstanceId("child-process")
        .build();
    doReturn(new FormDataValidationResponseDto(Map.of(), extraction))
        .when(client).validateFormData("form", request);

    var httpRequest = new MockHttpServletRequest();
    httpRequest.addHeader("X-XSRF-TOKEN", "csrf-header");
    httpRequest.setCookies(new Cookie("session", "unrelated"), new Cookie("XSRF-TOKEN", "csrf-cookie"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpRequest));
    try {
      assertThat(formValidationService.validateForm("form", request, "app").isValid()).isTrue();
    } finally {
      RequestContextHolder.resetRequestAttributes();
    }
    assertThat(request.getData()).isEqualTo(Map.of("carryOver", "original"));

    verify(documentsClient).validateReferences(List.of(new DocumentReference("document", "checksum")),
        Map.of("X-XSRF-TOKEN", "csrf-header", "Cookie", "XSRF-TOKEN=csrf-cookie"), "app");
  }

  @Test
  void validate_shouldSkipDocumentChecksWithoutAnExistingApplication() {
    var references = List.of(new FormDocumentReference("document", "checksum"));

    var request = FormDataValidationDto.builder().processInstanceId("process-definition").build();
    doReturn(new FormDataValidationResponseDto(Map.of(), references))
        .when(client).validateFormData("form", request);

    assertThat(formValidationService.validateForm("form", request, null).isValid()).isTrue();
    verifyNoInteractions(documentsClient);
  }

  @ParameterizedTest
  @ValueSource(ints = {400, 403, 404, 422})
  void validate_shouldTranslateRejectedDocumentReferences(int status) {
    var request = requestWithDocumentReference();
    var failure = mock(FeignException.class);
    doReturn(status).when(failure).status();
    doThrow(failure).when(documentsClient)
        .validateReferences(List.of(new DocumentReference("document", "checksum")), Map.of(), "app");

    try (var trace = MDC.putCloseable(TRACE_ID_KEY, "submission-trace")) {
      assertThatThrownBy(() -> formValidationService.validateForm("form", request, "app"))
          .isInstanceOfSatisfying(ValidationException.class, error -> {
            assertThat(error.getCode()).isEqualTo("VALIDATION_ERROR");
            assertThat(error.getTraceId()).isEqualTo("submission-trace");
            assertThat(error.getMessage()).isEqualTo("The form contains invalid document references or fields");
          });
    }
  }

  @Test
  void validate_shouldPropagateDocumentServiceFailure() {
    var request = requestWithDocumentReference();
    var failure = mock(FeignException.class);
    doReturn(503).when(failure).status();
    doThrow(failure).when(documentsClient)
        .validateReferences(List.of(new DocumentReference("document", "checksum")), Map.of(), "app");

    assertThatThrownBy(() -> formValidationService.validateForm("form", request, "app"))
        .isSameAs(failure);
  }

  private FormDataValidationDto requestWithDocumentReference() {
    var request = FormDataValidationDto.builder().build();
    doReturn(new FormDataValidationResponseDto(Map.of(), List.of(new FormDocumentReference("document", "checksum"))))
        .when(client).validateFormData("form", request);
    return request;
  }
}
