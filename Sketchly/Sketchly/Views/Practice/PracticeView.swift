//
//  PracticeView.swift
//  Sketchly
//

import SwiftUI
import SwiftData
import PencilKit

struct PracticeView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var modelContext
    @Environment(PremiumManager.self) private var premiumManager
    @Query private var progressRecords: [UserProgressModel]
    var associatedLesson: LessonModel? = nil

    @State private var viewModel = PracticeViewModel()
    @State private var showAIFeedback = false
    @State private var showPaywall = false
    @State private var showSaveAlert = false
    @State private var showEmptyCanvasAlert = false
    @State private var drawing = PKDrawing()
    @State private var lastPracticeRecordedAt: Date?
    @State private var lastSavedDrawing: PKDrawing?
    @State private var showCloseConfirmation = false
    @State private var showClearConfirmation = false
    @State private var showSaveErrorAlert = false

    /// True when the canvas has strokes that differ from the last saved drawing.
    private var hasUnsavedStrokes: Bool {
        !drawing.strokes.isEmpty && drawing != lastSavedDrawing
    }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                // Canvas
                DrawingCanvasView(
                    drawing: $drawing,
                    canvas: viewModel.canvasView,
                    toolPicker: viewModel.toolPicker
                )
                    .ignoresSafeArea()
                    .onAppear {
                        viewModel.startSession()
                    }

                // Bottom toolbar
                bottomToolbar
            }
            .navigationTitle(associatedLesson?.title ?? "Practice Canvas")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                // Only the lesson sheet is presented modally; in the Practice tab dismiss() is a no-op.
                if associatedLesson != nil {
                    ToolbarItem(placement: .navigationBarLeading) {
                        Button("Close") {
                            if hasUnsavedStrokes {
                                showCloseConfirmation = true
                            } else {
                                dismiss()
                            }
                        }
                    }
                }

                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    Button(action: {
                        viewModel.undoLastStroke()
                    }) {
                        Image(systemName: "arrow.uturn.backward")
                    }

                    Button(action: {
                        viewModel.redoLastStroke()
                    }) {
                        Image(systemName: "arrow.uturn.forward")
                    }

                    Button(action: {
                        showSaveAlert = true
                    }) {
                        Image(systemName: "square.and.arrow.down")
                    }
                }
            }
            .confirmationDialog("Unsaved Drawing", isPresented: $showCloseConfirmation, titleVisibility: .visible) {
                Button("Save and Close") {
                    Task {
                        // Keep the sheet open if the save failed so the strokes aren't lost.
                        if await saveDrawing() {
                            dismiss()
                        }
                    }
                }
                Button("Discard", role: .destructive) {
                    dismiss()
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("You have strokes that haven't been saved.")
            }
        }
        // Block swipe-to-dismiss of the lesson sheet so unsaved strokes go through the Close confirmation.
        .interactiveDismissDisabled(hasUnsavedStrokes)
        .sheet(isPresented: $showAIFeedback) {
            if let image = exportDrawingAsImage() {
                AIFeedbackView(drawingImage: image)
                    .environment(premiumManager)
            }
        }
        .sheet(isPresented: $showPaywall) {
            PaywallView()
                .environment(premiumManager)
        }
        .alert("Save Drawing", isPresented: $showSaveAlert) {
            Button("Save") {
                Task { await saveDrawing() }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Save this drawing to your practice sessions?")
        }
        .alert("Nothing to Review Yet", isPresented: $showEmptyCanvasAlert) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Draw something on the canvas first, then tap AI Feedback.")
        }
        .alert("Couldn't Save Drawing", isPresented: $showSaveErrorAlert) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Your drawing is still on the canvas. Please try saving again.")
        }
        .onAppear {
            AnalyticsService.shared.logScreenView(screenName: "Practice", screenClass: "PracticeView")
        }
    }

    // MARK: - Bottom Toolbar
    private var bottomToolbar: some View {
        HStack(spacing: 20) {
            // Clear
            ToolbarButton(icon: "trash", label: "Clear") {
                if !drawing.strokes.isEmpty {
                    showClearConfirmation = true
                }
            }
            .confirmationDialog("Clear Canvas?", isPresented: $showClearConfirmation, titleVisibility: .visible) {
                Button("Clear", role: .destructive) {
                    // Clear through the canvas so the binding updates via the delegate.
                    viewModel.clearCanvas()
                    drawing = PKDrawing()
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("This removes everything you've drawn.")
            }

            Spacer()

            // AI Feedback (premium)
            Button(action: {
                if premiumManager.isPremium {
                    if drawing.strokes.isEmpty {
                        showEmptyCanvasAlert = true
                    } else {
                        showAIFeedback = true
                        AnalyticsService.shared.track(.aiFeedbackRequested)
                    }
                } else {
                    showPaywall = true
                    AnalyticsService.shared.track(.paywallViewed(trigger: "ai_feedback"))
                }
                HapticManager.impact(style: .medium)
            }) {
                HStack(spacing: 8) {
                    Image(systemName: "brain.head.profile")
                    Text("AI Feedback")
                        .fontWeight(.semibold)
                    if !premiumManager.isPremium {
                        PremiumBadge(style: .compact)
                    }
                }
                .font(.subheadline)
                .foregroundColor(.white)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(
                    LinearGradient(
                        colors: [.orange, .pink],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                )
                .cornerRadius(12)
            }

            Spacer()

            // Gallery share (premium)
            ToolbarButton(icon: "square.and.arrow.up", label: "Share") {
                if premiumManager.isPremium {
                    // Share action
                } else {
                    showPaywall = true
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .background(
            Color(.systemBackground)
                .shadow(color: .black.opacity(0.1), radius: 8, x: 0, y: -2)
        )
    }

    private func exportDrawingAsImage() -> UIImage? {
        let bounds = drawing.bounds.isEmpty ?
            CGRect(x: 0, y: 0, width: 400, height: 400) :
            drawing.bounds.insetBy(dx: -20, dy: -20)
        return drawing.image(from: bounds, scale: UIScreen.main.scale)
    }

    /// Saves the current drawing. Returns `true` only if the model context saved successfully.
    @discardableResult
    private func saveDrawing() async -> Bool {
        let drawingData = drawing.dataRepresentation()
        let duration = Int(Date().timeIntervalSince(viewModel.sessionStartTime))

        let session = DrawingSessionModel(
            lessonId: associatedLesson?.id,
            canvasData: drawingData,
            durationSeconds: duration
        )
        modelContext.insert(session)

        // Credit only time not already counted by an earlier save in this session
        let now = Date()
        let countedFrom = max(viewModel.sessionStartTime, lastPracticeRecordedAt ?? .distantPast)
        if let progress = progressRecords.first {
            LessonService.shared.recordPractice(
                progress: progress,
                durationSeconds: Int(now.timeIntervalSince(countedFrom))
            )
        }
        do {
            try modelContext.save()
        } catch {
            // Drop the unsaved session/progress changes so a retry doesn't double-insert.
            modelContext.rollback()
            showSaveErrorAlert = true
            return false
        }
        lastPracticeRecordedAt = now
        lastSavedDrawing = drawing

        AnalyticsService.shared.track(.drawingSessionSaved)
        HapticManager.notification(type: .success)
        ReviewManager.shared.recordSuccessfulAction()
        return true
    }
}

// MARK: - Toolbar Button
struct ToolbarButton: View {
    let icon: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.title3)
                Text(label)
                    .font(.caption2)
            }
            .foregroundColor(.secondary)
        }
    }
}
