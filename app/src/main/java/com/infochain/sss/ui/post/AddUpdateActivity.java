package com.infochain.sss.ui.post;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.storage.UploadTask;
import com.infochain.sss.R;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.StorageRepository;
import com.infochain.sss.ui.auth.AccountDisabledActivity;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.ContentModerationHelper;
import com.infochain.sss.util.DateTimeUtils;
import com.infochain.sss.util.ReportFormValidator;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class AddUpdateActivity extends AppCompatActivity {

    public static final String EXTRA_EDIT_INFO_ID = "extra_edit_info_id";

    private final AppStore store = AppStore.getInstance();
    private String editInfoId = null;

    private TextInputLayout tilTitle, tilAudience, tilLocation, tilDesc;
    private TextInputEditText etTitle, etAudience, etLocation, etDesc;
    private Spinner spCategory, spSource;
    private CheckBox cbUrgent;
    private MaterialButton btnPickStart, btnPickEnd, btnRecordAudio, btnSubmit;
    private LinearLayout layoutPhotoPreview, layoutAudioPreview, layoutVideoPreview;
    private ScrollView scrollAddUpdate;
    private ImageView ivCapturedPhoto;
    private ProgressBar pbUploadProgress;
    private TextView tvMediaStatus, tvHeaderTitle, tvAddError, tvAudioLabel, tvVideoLabel;

    private final Calendar startCal = Calendar.getInstance();
    private final Calendar endCal = Calendar.getInstance();

    private File photoFile;
    private String photoMimeType = "image/jpeg";
    private File audioFile;
    private File videoFile;
    private String videoMimeType = "video/mp4";
    private boolean hasPhoto = false;
    private boolean hasAudio = false;
    private boolean hasVideo = false;
    private String existingMediaUrl = null;
    private String existingAudioUrl = null;
    private String existingVideoUrl = null;
    private boolean isRecordingAudio = false;
    private MediaRecorder audioRecorder;
    private UploadTask activeUploadTask;
    private boolean isSubmitting = false;
    private boolean uploadCancelled = false;
    private boolean savedSuccessfully = false;
    private String draftInfoId = null;
    // M4: Track newly uploaded Storage URLs in this draft session so abandoned drafts are cleaned up
    private final List<String> uploadedDraftUrls = new ArrayList<>();
    // L2: Track temporary local cache files created in this screen so onDestroy cleans them up
    private final List<File> tempCacheFiles = new ArrayList<>();

    private final ActivityResultLauncher<Uri> takePhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
                if (ok && photoFile != null && photoFile.exists() && photoFile.length() > 0) {
                    photoMimeType = "image/jpeg";
                    hasPhoto = true;
                    layoutPhotoPreview.setVisibility(View.VISIBLE);
                    Glide.with(this).load(photoFile).centerCrop().into(ivCapturedPhoto);
                    updateMediaStatus();
                } else {
                    if (photoFile != null && photoFile.exists() && photoFile.length() == 0) {
                        photoFile.delete();
                    }
                    Toast.makeText(this, "Photo capture cancelled.", Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> pickPhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) handleGalleryPhoto(uri);
            });

    private final ActivityResultLauncher<String> pickVideoLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) handleGalleryVideo(uri);
            });

    private final ActivityResultLauncher<Uri> captureVideoLauncher =
            registerForActivityResult(new ActivityResultContracts.CaptureVideo(), ok -> {
                if (ok && videoFile != null && videoFile.exists() && videoFile.length() > 0) {
                    videoMimeType = "video/mp4";
                    hasVideo = true;
                    layoutVideoPreview.setVisibility(View.VISIBLE);
                    tvVideoLabel.setText("\uD83C\uDFA5 Video clip ready (" + Math.max(1, videoFile.length() / 1024) + " KB)");
                    updateMediaStatus();
                } else {
                    if (videoFile != null && videoFile.exists() && videoFile.length() == 0) {
                        videoFile.delete();
                    }
                    Toast.makeText(this, "Video recording cancelled.", Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> cameraPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchPhotoCamera();
                else Toast.makeText(this, "Camera permission denied.", Toast.LENGTH_SHORT).show();
            });

    private final ActivityResultLauncher<String> audioPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) toggleAudioRecording();
                else Toast.makeText(this, "Microphone permission denied.", Toast.LENGTH_SHORT).show();
            });

    private final ActivityResultLauncher<String[]> videoPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), map -> {
                boolean cam = Boolean.TRUE.equals(map.get(Manifest.permission.CAMERA));
                boolean mic = Boolean.TRUE.equals(map.get(Manifest.permission.RECORD_AUDIO));
                if (cam && mic) launchVideoCamera();
                else Toast.makeText(this, "Camera and microphone permissions are required for video.", Toast.LENGTH_SHORT).show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (store.isCurrentUserDisabled()) {
            Intent intent = new Intent(this, AccountDisabledActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        setContentView(R.layout.activity_add_update);

        tilTitle = findViewById(R.id.tilAddTitle);
        tilAudience = findViewById(R.id.tilAddAudience);
        tilLocation = findViewById(R.id.tilAddLocation);
        tilDesc = findViewById(R.id.tilAddDesc);
        etTitle = findViewById(R.id.etAddTitle);
        etAudience = findViewById(R.id.etAddAudience);
        etLocation = findViewById(R.id.etAddLocation);
        etDesc = findViewById(R.id.etAddDesc);
        spCategory = findViewById(R.id.spAddCategory);
        spSource = findViewById(R.id.spAddSource);
        cbUrgent = findViewById(R.id.cbUrgent);
        btnPickStart = findViewById(R.id.btnPickStart);
        btnPickEnd = findViewById(R.id.btnPickEnd);
        btnRecordAudio = findViewById(R.id.btnRecordAudio);
        btnSubmit = findViewById(R.id.btnSubmitUpdate);
        layoutPhotoPreview = findViewById(R.id.layoutPhotoPreview);
        scrollAddUpdate = findViewById(R.id.scrollAddUpdate);
        layoutAudioPreview = findViewById(R.id.layoutAudioPreview);
        layoutVideoPreview = findViewById(R.id.layoutVideoPreview);
        ivCapturedPhoto = findViewById(R.id.ivCapturedPhoto);
        pbUploadProgress = findViewById(R.id.pbUploadProgress);
        tvMediaStatus = findViewById(R.id.tvMediaAttachmentStatus);
        tvHeaderTitle = findViewById(R.id.tvAddHeaderTitle);
        tvAddError = findViewById(R.id.tvAddError);
        tvAudioLabel = findViewById(R.id.tvAudioPreviewLabel);
        tvVideoLabel = findViewById(R.id.tvVideoPreviewLabel);

        spCategory.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, Constants.POST_CATEGORIES));
        spSource.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, Constants.SOURCES));

        endCal.add(Calendar.HOUR_OF_DAY, 2);

        editInfoId = getIntent().getStringExtra(EXTRA_EDIT_INFO_ID);
        if (editInfoId != null) {
            InfoItem existing = store.findInfoById(editInfoId);
            if (existing != null && store.isOwnContribution(existing.authorUid, existing.authorKey, existing.author)) {
                tvHeaderTitle.setText("Edit update");
                btnSubmit.setText("Save changes");
                etTitle.setText(existing.title);
                etAudience.setText(existing.audience);
                etLocation.setText(existing.location);
                etDesc.setText(existing.description);
                cbUrgent.setChecked(existing.urgent);
                for (int i = 0; i < Constants.POST_CATEGORIES.length; i++) {
                    if (Constants.POST_CATEGORIES[i].equals(existing.category)) {
                        spCategory.setSelection(i);
                        break;
                    }
                }
                for (int i = 0; i < Constants.SOURCES.length; i++) {
                    if (Constants.SOURCES[i].equals(existing.source)) {
                        spSource.setSelection(i);
                        break;
                    }
                }
                long sMs = DateTimeUtils.parseIsoMillis(existing.start);
                long eMs = DateTimeUtils.parseIsoMillis(existing.end);
                if (sMs > 0) startCal.setTimeInMillis(sMs);
                if (eMs > 0) endCal.setTimeInMillis(eMs);

                existingMediaUrl = existing.mediaUrl;
                existingAudioUrl = existing.audioUrl;
                existingVideoUrl = existing.videoUrl;

                if (existingMediaUrl != null && !existingMediaUrl.isEmpty()) {
                    layoutPhotoPreview.setVisibility(View.VISIBLE);
                    Glide.with(this).load(StorageRepository.resolveDisplayUrl(existingMediaUrl)).centerCrop().into(ivCapturedPhoto);
                }
                if (existingAudioUrl != null && !existingAudioUrl.isEmpty()) {
                    layoutAudioPreview.setVisibility(View.VISIBLE);
                    tvAudioLabel.setText("\uD83C\uDFA4 Existing audio attached");
                }
                if (existingVideoUrl != null && !existingVideoUrl.isEmpty()) {
                    layoutVideoPreview.setVisibility(View.VISIBLE);
                    tvVideoLabel.setText("\uD83C\uDFA5 Existing video attached");
                }
            } else {
                editInfoId = null;
            }
        }
        updateDateButtons();

        findViewById(R.id.btnCloseAdd).setOnClickListener(v -> handleCloseRequest());
        btnPickStart.setOnClickListener(v -> pickDateTime(startCal));
        btnPickEnd.setOnClickListener(v -> pickDateTime(endCal));

        findViewById(R.id.btnTakePhoto).setOnClickListener(v -> {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchPhotoCamera();
            } else {
                cameraPermLauncher.launch(Manifest.permission.CAMERA);
            }
        });

        findViewById(R.id.btnPickPhoto).setOnClickListener(v -> pickPhotoLauncher.launch("image/*"));

        findViewById(R.id.btnRemovePhoto).setOnClickListener(v -> {
            hasPhoto = false;
            photoFile = null;
            existingMediaUrl = null;
            layoutPhotoPreview.setVisibility(View.GONE);
            updateMediaStatus();
        });

        findViewById(R.id.btnRemoveAudio).setOnClickListener(v -> {
            hasAudio = false;
            audioFile = null;
            existingAudioUrl = null;
            layoutAudioPreview.setVisibility(View.GONE);
            updateMediaStatus();
        });

        findViewById(R.id.btnRemoveVideo).setOnClickListener(v -> {
            hasVideo = false;
            videoFile = null;
            existingVideoUrl = null;
            layoutVideoPreview.setVisibility(View.GONE);
            updateMediaStatus();
        });

        btnRecordAudio.setOnClickListener(v -> {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                toggleAudioRecording();
            } else {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO);
            }
        });

        findViewById(R.id.btnRecordVideo).setOnClickListener(v -> {
            boolean hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
            boolean hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            if (hasCam && hasMic) {
                launchVideoCamera();
            } else {
                videoPermLauncher.launch(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO});
            }
        });

        findViewById(R.id.btnPickVideo).setOnClickListener(v -> pickVideoLauncher.launch("video/*"));

        btnSubmit.setOnClickListener(v -> submitUpdate());
    }

    private void handleGalleryPhoto(Uri uri) {
        try {
            String detectedMime = getContentResolver().getType(uri);
            boolean isPng = "image/png".equalsIgnoreCase(detectedMime);
            InputStream is = getContentResolver().openInputStream(uri);
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (is != null) is.close();
            if (bmp == null) {
                Toast.makeText(this, "Could not read selected photo.", Toast.LENGTH_SHORT).show();
                return;
            }
            String ext = isPng ? ".png" : ".jpg";
            File out = new File(getCacheDir(), "gallery_" + System.currentTimeMillis() + ext);
            tempCacheFiles.add(out);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(isPng ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, isPng ? 100 : 85, fos);
            }
            bmp.recycle();
            photoFile = out;
            photoMimeType = isPng ? "image/png" : "image/jpeg";
            hasPhoto = true;
            layoutPhotoPreview.setVisibility(View.VISIBLE);
            Glide.with(this).load(photoFile).centerCrop().into(ivCapturedPhoto);
            updateMediaStatus();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to load selected photo.", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleGalleryVideo(Uri uri) {
        try {
            String detectedMime = getContentResolver().getType(uri);
            String normalizedMime = ReportFormValidator.normalizeBaseMime(detectedMime);
            // M4: Validate video MIME type against storage.rules allowlist before copying or uploading
            if (!normalizedMime.isEmpty() && !ReportFormValidator.isAllowedVideoMime(normalizedMime)) {
                Toast.makeText(this, "Unsupported video format (" + normalizedMime + "). Use MP4, MOV, WebM, or 3GP.", Toast.LENGTH_LONG).show();
                return;
            }
            String safeMime = !normalizedMime.isEmpty() ? normalizedMime : "video/mp4";
            String ext = "video/quicktime".equals(safeMime) ? ".mov"
                    : ("video/webm".equals(safeMime) ? ".webm" : ".mp4");
            File out = new File(getCacheDir(), "gallery_video_" + System.currentTimeMillis() + ext);
            tempCacheFiles.add(out);
            long totalBytes = 0L;
            try (InputStream is = getContentResolver().openInputStream(uri);
                 FileOutputStream fos = new FileOutputStream(out)) {
                if (is == null) {
                    Toast.makeText(this, "Could not open selected video.", Toast.LENGTH_SHORT).show();
                    return;
                }
                byte[] buf = new byte[16384];
                int read;
                while ((read = is.read(buf)) != -1) {
                    totalBytes += read;
                    if (totalBytes > StorageRepository.MAX_MEDIA_BYTES) {
                        out.delete();
                        Toast.makeText(this, "Selected video exceeds the 15 MB upload limit.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    fos.write(buf, 0, read);
                }
            }
            if (totalBytes <= 0) {
                out.delete();
                Toast.makeText(this, "Selected video file is empty.", Toast.LENGTH_SHORT).show();
                return;
            }
            videoFile = out;
            videoMimeType = safeMime;
            hasVideo = true;
            layoutVideoPreview.setVisibility(View.VISIBLE);
            tvVideoLabel.setText("\uD83C\uDFA5 Gallery video ready (" + Math.max(1, totalBytes / 1024) + " KB)");
            updateMediaStatus();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to load selected video: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void pickDateTime(Calendar cal) {
        new DatePickerDialog(this, (view, y, m, d) -> {
            cal.set(Calendar.YEAR, y);
            cal.set(Calendar.MONTH, m);
            cal.set(Calendar.DAY_OF_MONTH, d);
            new TimePickerDialog(this, (tv, h, min) -> {
                cal.set(Calendar.HOUR_OF_DAY, h);
                cal.set(Calendar.MINUTE, min);
                updateDateButtons();
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void updateDateButtons() {
        btnPickStart.setText("Start: " + DateTimeUtils.formatDisplayDateTime(startCal.getTimeInMillis()));
        btnPickEnd.setText("End: " + DateTimeUtils.formatDisplayDateTime(endCal.getTimeInMillis()));
    }

    private void launchPhotoCamera() {
        try {
            photoFile = new File(getCacheDir(), "photo_" + System.currentTimeMillis() + ".jpg");
            tempCacheFiles.add(photoFile);
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photoFile);
            takePhotoLauncher.launch(uri);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open camera: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void launchVideoCamera() {
        try {
            videoFile = new File(getCacheDir(), "video_" + System.currentTimeMillis() + ".mp4");
            tempCacheFiles.add(videoFile);
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", videoFile);
            captureVideoLauncher.launch(uri);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open video camera: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleAudioRecording() {
        if (!isRecordingAudio) {
            try {
                audioFile = new File(getCacheDir(), "audio_" + System.currentTimeMillis() + ".m4a");
                tempCacheFiles.add(audioFile);
                audioRecorder = new MediaRecorder();
                audioRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                audioRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                audioRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                audioRecorder.setOutputFile(audioFile.getAbsolutePath());
                audioRecorder.prepare();
                audioRecorder.start();
                isRecordingAudio = true;
                btnRecordAudio.setText("Stop Audio");
                tvMediaStatus.setVisibility(View.VISIBLE);
                tvMediaStatus.setText("\uD83D\uDD34 Recording audio...");
            } catch (Exception e) {
                Toast.makeText(this, "Audio recording failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                stopAudioRecorderSafely();
            }
        } else {
            stopAudioRecorderSafely();
            if (audioFile != null && audioFile.exists() && audioFile.length() > 0) {
                hasAudio = true;
                layoutAudioPreview.setVisibility(View.VISIBLE);
                tvAudioLabel.setText("\uD83C\uDFA4 Audio recording ready");
            }
            btnRecordAudio.setText("Record Audio");
            updateMediaStatus();
        }
    }

    private void stopAudioRecorderSafely() {
        isRecordingAudio = false;
        if (audioRecorder != null) {
            try { audioRecorder.stop(); } catch (Exception ignored) {}
            try { audioRecorder.release(); } catch (Exception ignored) {}
            audioRecorder = null;
        }
    }

    private void updateMediaStatus() {
        StringBuilder sb = new StringBuilder();
        if (hasPhoto) sb.append("\uD83D\uDCF7 Photo ready  ");
        if (hasAudio) sb.append("\uD83C\uDFA4 Audio ready  ");
        if (hasVideo) sb.append("\uD83C\uDFA5 Video ready");
        String txt = sb.toString().trim();
        tvMediaStatus.setText(txt);
        tvMediaStatus.setVisibility(txt.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void submitUpdate() {
        tvAddError.setVisibility(View.GONE);
        tilTitle.setError(null);
        tilAudience.setError(null);
        tilLocation.setError(null);
        tilDesc.setError(null);

        if (isRecordingAudio) {
            showFormError("Stop audio recording before posting.");
            return;
        }
        String title = text(etTitle);
        String audience = text(etAudience);
        String location = text(etLocation);
        String desc = text(etDesc);

        // M4: Validate all report field lengths & video MIME against firestore.rules/storage.rules BEFORE uploading
        ReportFormValidator.ValidationResult validation = ReportFormValidator.validateReportForm(
                title, location, desc, audience,
                startCal.getTimeInMillis(), endCal.getTimeInMillis(),
                hasVideo, videoMimeType
        );
        if (!validation.valid) {
            if (validation.field == ReportFormValidator.Field.TITLE) failValidation(tilTitle, etTitle, validation.message);
            else if (validation.field == ReportFormValidator.Field.LOCATION) failValidation(tilLocation, etLocation, validation.message);
            else if (validation.field == ReportFormValidator.Field.DESCRIPTION) failValidation(tilDesc, etDesc, validation.message);
            else if (validation.field == ReportFormValidator.Field.AUDIENCE) failValidation(tilAudience, etAudience, validation.message);
            else showFormError(validation.message);
            return;
        }

        if (isSubmitting) {
            return;
        }

        // Content safety screening: warn user on violent/abusive language and auto-flag for Admin review
        ContentModerationHelper.AnalysisResult modAnalysis = ContentModerationHelper.analyze(title, desc);
        if (modAnalysis.isFlagged()) {
            new AlertDialog.Builder(this)
                    .setTitle("\u26A0 Community Safety Warning")
                    .setMessage("Your post appears to contain violent or harmful content (" + modAnalysis.summary + ").\n\n"
                            + "Posts violating InfoChain safety guidelines are automatically flagged for Admin moderation and may be taken down or result in account suspension.\n\n"
                            + "Please edit your post to keep community updates safe, or continue only if this is a legitimate local safety notice.")
                    .setPositiveButton("Edit Post", (d, w) -> etDesc.requestFocus())
                    .setNegativeButton("Submit for Admin Review", (d, w) -> proceedSubmitUpdate(title, audience, location, desc))
                    .show();
            return;
        }

        proceedSubmitUpdate(title, audience, location, desc);
    }

    private void proceedSubmitUpdate(String title, String audience, String location, String desc) {
        if (isSubmitting) {
            return;
        }
        isSubmitting = true;
        uploadCancelled = false;
        btnSubmit.setEnabled(false);
        btnSubmit.setText("Uploading & posting...");
        pbUploadProgress.setVisibility(View.VISIBLE);
        pbUploadProgress.setIndeterminate(true);

        if (draftInfoId == null) {
            draftInfoId = editInfoId != null ? editInfoId : ("i" + System.currentTimeMillis());
        }
        String infoId = draftInfoId;
        String category = spCategory.getSelectedItem().toString();
        String source = spSource.getSelectedItem().toString();

        InfoItem item = new InfoItem();
        item.id = infoId;
        item.title = title;
        item.category = category;
        item.icon = Constants.iconForCategory(category);
        item.location = location;
        item.start = DateTimeUtils.formatIsoFromCalendar(startCal);
        item.end = DateTimeUtils.formatIsoFromCalendar(endCal);
        item.audience = audience;
        item.description = desc;
        item.source = source;
        item.urgent = cbUrgent.isChecked();
        item.verified = false;
        item.mediaUrl = existingMediaUrl;
        item.audioUrl = existingAudioUrl;
        item.videoUrl = existingVideoUrl;

        uploadAttachmentsThenSave(item);
    }

    private void handleCloseRequest() {
        if (isSubmitting) {
            uploadCancelled = true;
            isSubmitting = false;
            if (activeUploadTask != null && activeUploadTask.isInProgress()) {
                activeUploadTask.cancel();
            }
            store.getStorageRepo().cancelActiveUpload();
            activeUploadTask = null;
            btnSubmit.setEnabled(true);
            btnSubmit.setText("Retry upload");
            pbUploadProgress.setVisibility(View.GONE);
            updateMediaStatus();
            showFormError("Upload cancelled. Tap Retry upload or close again to exit.");
            return;
        }
        finish();
    }

    private void failValidation(TextInputLayout til, TextInputEditText et, String msg) {
        til.setError(msg);
        showFormError(msg);
        et.requestFocus();
    }

    private void showFormError(String msg) {
        tvAddError.setText(msg);
        tvAddError.setVisibility(View.VISIBLE);
        if (scrollAddUpdate != null) {
            scrollAddUpdate.post(() -> scrollAddUpdate.smoothScrollTo(0, 0));
        }
    }

    private void uploadAttachmentsThenSave(InfoItem item) {
        StorageRepository storage = store.getStorageRepo();

        Runnable resetRetry = () -> {
            isSubmitting = false;
            activeUploadTask = null;
            btnSubmit.setEnabled(true);
            btnSubmit.setText("Retry upload");
            pbUploadProgress.setVisibility(View.GONE);
            updateMediaStatus();
        };

        Runnable stepSave = () -> {
            if (isFinishing() || isDestroyed() || uploadCancelled) return;
            activeUploadTask = null;
            btnSubmit.setText("Saving to Firestore...");
            tvMediaStatus.setVisibility(View.VISIBLE);
            tvMediaStatus.setText("Saving update...");
            pbUploadProgress.setIndeterminate(true);
            if (editInfoId != null) {
                store.editInfo(item, (ok, msg) -> {
                    if (isFinishing() || isDestroyed() || uploadCancelled) return;
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    if (ok) {
                        savedSuccessfully = true;
                        uploadedDraftUrls.clear();
                        finish();
                    } else {
                        showFormError(msg);
                        resetRetry.run();
                    }
                });
            } else {
                store.addInfo(item, (ok, msg) -> {
                    if (isFinishing() || isDestroyed() || uploadCancelled) return;
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    if (ok) {
                        savedSuccessfully = true;
                        uploadedDraftUrls.clear();
                        finish();
                    } else {
                        showFormError(msg);
                        resetRetry.run();
                    }
                });
            }
        };

        Runnable stepVideo = () -> {
            if (isFinishing() || isDestroyed() || uploadCancelled) return;
            if (hasVideo && videoFile != null) {
                activeUploadTask = storage.uploadUpdateMedia(item.id, "video", videoFile, videoMimeType, new StorageRepository.UploadCallback() {
                    @Override public void onProgress(int pct) {
                        if (isFinishing() || isDestroyed() || uploadCancelled) return;
                        pbUploadProgress.setIndeterminate(false);
                        pbUploadProgress.setProgress(pct);
                        btnSubmit.setText("Uploading video " + pct + "%...");
                        tvMediaStatus.setVisibility(View.VISIBLE);
                        tvMediaStatus.setText("\uD83C\uDFA5 Uploading video: " + pct + "%");
                    }
                    @Override public void onSuccess(String url) {
                        if (url != null) uploadedDraftUrls.add(url);
                        if (isFinishing() || isDestroyed() || uploadCancelled) {
                            cleanupAbandonedDraftUploads();
                            return;
                        }
                        existingVideoUrl = url;
                        item.videoUrl = url;
                        hasVideo = false;
                        stepSave.run();
                    }
                    @Override public void onError(String m) {
                        if (isFinishing() || isDestroyed() || uploadCancelled) return;
                        showFormError("Video upload failed: " + m);
                        resetRetry.run();
                    }
                });
            } else {
                stepSave.run();
            }
        };

        Runnable stepAudio = () -> {
            if (isFinishing() || isDestroyed() || uploadCancelled) return;
            if (hasAudio && audioFile != null) {
                activeUploadTask = storage.uploadUpdateMedia(item.id, "audio", audioFile, "audio/mp4", new StorageRepository.UploadCallback() {
                    @Override public void onProgress(int pct) {
                        if (isFinishing() || isDestroyed() || uploadCancelled) return;
                        pbUploadProgress.setIndeterminate(false);
                        pbUploadProgress.setProgress(pct);
                        btnSubmit.setText("Uploading audio " + pct + "%...");
                        tvMediaStatus.setVisibility(View.VISIBLE);
                        tvMediaStatus.setText("\uD83C\uDFA4 Uploading audio: " + pct + "%");
                    }
                    @Override public void onSuccess(String url) {
                        if (url != null) uploadedDraftUrls.add(url);
                        if (isFinishing() || isDestroyed() || uploadCancelled) {
                            cleanupAbandonedDraftUploads();
                            return;
                        }
                        existingAudioUrl = url;
                        item.audioUrl = url;
                        hasAudio = false;
                        stepVideo.run();
                    }
                    @Override public void onError(String m) {
                        if (isFinishing() || isDestroyed() || uploadCancelled) return;
                        showFormError("Audio upload failed: " + m);
                        resetRetry.run();
                    }
                });
            } else {
                stepVideo.run();
            }
        };

        if (hasPhoto && photoFile != null) {
            File uploadPhoto = "image/png".equalsIgnoreCase(photoMimeType) ? photoFile : compressPhotoIfNeeded(photoFile);
            activeUploadTask = storage.uploadUpdateMedia(item.id, "photo", uploadPhoto, photoMimeType, new StorageRepository.UploadCallback() {
                @Override public void onProgress(int pct) {
                    if (isFinishing() || isDestroyed() || uploadCancelled) return;
                    pbUploadProgress.setIndeterminate(false);
                    pbUploadProgress.setProgress(pct);
                    btnSubmit.setText("Uploading photo " + pct + "%...");
                    tvMediaStatus.setVisibility(View.VISIBLE);
                    tvMediaStatus.setText("\uD83D\uDCF7 Uploading photo: " + pct + "%");
                }
                @Override public void onSuccess(String url) {
                    if (url != null) uploadedDraftUrls.add(url);
                    if (isFinishing() || isDestroyed() || uploadCancelled) {
                        cleanupAbandonedDraftUploads();
                        return;
                    }
                    existingMediaUrl = url;
                    item.mediaUrl = url;
                    hasPhoto = false;
                    stepAudio.run();
                }
                @Override public void onError(String m) {
                    if (isFinishing() || isDestroyed() || uploadCancelled) return;
                    showFormError("Photo upload failed: " + m);
                    resetRetry.run();
                }
            });
        } else {
            stepAudio.run();
        }
    }

    private File compressPhotoIfNeeded(File source) {
        if (source == null || !source.exists()) return source;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(source.getAbsolutePath(), bounds);
            int maxDim = 1600;
            int sample = 1;
            while ((bounds.outWidth / sample) > maxDim || (bounds.outHeight / sample) > maxDim) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(source.getAbsolutePath(), opts);
            if (bmp == null) return source;
            File out = new File(getCacheDir(), "compressed_" + source.getName());
            tempCacheFiles.add(out);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos);
            }
            bmp.recycle();
            return out.exists() && out.length() > 0 ? out : source;
        } catch (Exception e) {
            return source;
        }
    }

    private String text(TextInputEditText et) {
        return et.getText() != null ? et.getText().toString().trim() : "";
    }

    private void cleanupAbandonedDraftUploads() {
        StorageRepository storage = store.getStorageRepo();
        ReportFormValidator.cleanupAbandonedDraftUploads(savedSuccessfully, uploadedDraftUrls, storage::deleteByUrl);
    }

    private void cleanupTempCacheFiles() {
        for (File f : tempCacheFiles) {
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        tempCacheFiles.clear();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uploadCancelled = true;
        if (activeUploadTask != null && activeUploadTask.isInProgress()) {
            activeUploadTask.cancel();
        }
        store.getStorageRepo().cancelActiveUpload();
        stopAudioRecorderSafely();
        cleanupAbandonedDraftUploads();
        cleanupTempCacheFiles();
    }
}
