
package com.documentsummary.backend.controller;

import com.documentsummary.backend.service.AiSummaryService;
import com.documentsummary.backend.service.OcrService;
import com.documentsummary.backend.service.PdfExtractionService;

import net.sourceforge.tess4j.TesseractException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.client.HttpServerErrorException;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@CrossOrigin(origins = "https://saar-ai-frontend.vercel.app")
@RestController
public class DocumentController {

    @Autowired
    private PdfExtractionService pdfExtractionService;

    @Autowired
    private OcrService ocrService;

    @Autowired
    private AiSummaryService aiSummaryService;

    @PostMapping("/api/documents/process")
    public ResponseEntity<Map<String, Object>> processDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam("summaryLength") String summaryLength
    ) {

        Map<String, Object> response = new HashMap<>();

        // Validate uploaded file
        if (file == null || file.isEmpty()) {
            response.put("error", "The uploaded file is empty.");

            return ResponseEntity
                    .badRequest()
                    .body(response);
        }

        String contentType = file.getContentType();

        String extractedText;
        Integer pageCount = null;

        try {

            // PDF extraction
            if ("application/pdf".equals(contentType)) {

                PdfExtractionService.ExtractionResult result =
                        pdfExtractionService.extractText(file.getBytes());

                extractedText = result.getText();
                pageCount = result.getPageCount();

            }

            // Image OCR extraction
            else if ("image/png".equals(contentType)
                    || "image/jpeg".equals(contentType)) {

                extractedText = ocrService.extractText(file.getBytes());

            }

            // Unsupported file
            else {

                response.put(
                        "error",
                        "Unsupported file type. Please upload a PDF, PNG, or JPG file."
                );

                return ResponseEntity
                        .badRequest()
                        .body(response);
            }

            // Generate AI summary
            AiSummaryService.SummaryResult aiResult =
                    aiSummaryService.generateSummary(
                            extractedText,
                            summaryLength
                    );

            // Prepare successful response
            response.put("fileName", file.getOriginalFilename());
            response.put("extractedText", extractedText);

            if (pageCount != null) {
                response.put("pageCount", pageCount);
            }

            response.put("summaryLength", summaryLength);
            response.put("summary", aiResult.getSummary());
            response.put("keyPoints", aiResult.getKeyPoints());

            response.put(
                    "improvementSuggestions",
                    aiResult.getImprovementSuggestions()
            );

            return ResponseEntity.ok(response);

        } catch (IOException e) {

            e.printStackTrace();

            response.put(
                    "error",
                    "Unable to read the uploaded document."
            );

            return ResponseEntity
                    .status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(response);

        } catch (TesseractException e) {

            e.printStackTrace();

            response.put(
                    "error",
                    "Unable to extract text from the uploaded image."
            );

            return ResponseEntity
                    .status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(response);

        }

        // Gemini overload: frontend will retry this response
        catch (HttpServerErrorException.ServiceUnavailable e) {

            System.err.println(
                    "Gemini is experiencing high demand. Returning 503 to frontend."
            );

            response.put(
                    "error",
                    "The current AI model is experiencing high demand. Please try again in a few minutes. 😊"
            );

            response.put(
                    "errorCode",
                    "GEMINI_OVERLOAD"
            );

            return ResponseEntity
                    .status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(response);

        }

        // Other Gemini server errors
        catch (HttpServerErrorException e) {

            e.printStackTrace();

            response.put(
                    "error",
                    "The AI service is temporarily unavailable. Please try again later."
            );

            response.put(
                    "errorCode",
                    "GEMINI_SERVER_ERROR"
            );

            return ResponseEntity
                    .status(HttpStatus.BAD_GATEWAY)
                    .body(response);

        }

        // Unexpected errors
        catch (Exception e) {

            e.printStackTrace();

            response.put(
                    "error",
                    "Summary generation failed. Please try again."
            );

            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(response);
        }
    }

    // Handle files exceeding the configured upload limit
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleFileTooLarge() {

        Map<String, Object> response = new HashMap<>();

        response.put(
                "error",
                "File is too large. Maximum size is 10MB."
        );

        return ResponseEntity
                .status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(response);
    }
}
