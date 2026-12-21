import SwiftUI
import AVKit
import MediaPlayer

struct PlayerView: View {
    let videoURL: URL
    let title: String

    @Environment(\.dismiss) private var dismiss
    @State private var player: AVPlayer?
    @State private var isPlaying = true
    @State private var showControls = true
    @State private var isLocked = false
    @State private var isAspectFill = false
    @State private var speedIndex = 1
    private let speeds: [Float] = [0.5, 1.0, 1.25, 1.5, 2.0]

    @State private var currentTime: Double = 0
    @State private var duration: Double = 1
    @State private var gestureText: String?
    @State private var timeObserver: Any?

    var body: some View {
        GeometryReader { geo in
            ZStack {
                Color.black.ignoresSafeArea()

                if let player = player {
                    CustomVideoLayer(player: player, isFill: isAspectFill)
                        .ignoresSafeArea()
                        .contentShape(Rectangle())
                        .onTapGesture(count: 2) { location in
                            guard !isLocked else { return }
                            if location.x < geo.size.width / 2 {
                                seek(by: -10)
                                showFeedback("-10s")
                            } else {
                                seek(by: 10)
                                showFeedback("+10s")
                            }
                        }
                        .onTapGesture(count: 1) {
                            guard !isLocked else { return }
                            withAnimation { showControls.toggle() }
                        }
                        .gesture(
                            DragGesture(minimumDistance: 20)
                                .onChanged { value in
                                    guard !isLocked else { return }
                                    let dx = value.translation.width
                                    let dy = -value.translation.height
                                    if abs(dx) > abs(dy) {
                                        let delta = Double(dx / geo.size.width) * 30
                                        showFeedback(delta >= 0 ? "+\(Int(delta))s" : "\(Int(delta))s")
                                    } else if value.startLocation.x < geo.size.width / 2 {
                                        let b = min(max(UIScreen.main.brightness + (dy / geo.size.height) * 0.05, 0.05), 1.0)
                                        UIScreen.main.brightness = b
                                        showFeedback("Brightness: \(Int(b * 100))%")
                                    } else {
                                        showFeedback("Volume Swipe")
                                    }
                                }
                                .onEnded { value in
                                    guard !isLocked else { return }
                                    let dx = value.translation.width
                                    let dy = -value.translation.height
                                    if abs(dx) > abs(dy) {
                                        let delta = Double(dx / geo.size.width) * 30
                                        seek(by: delta)
                                    }
                                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
                                        gestureText = nil
                                    }
                                }
                        )
                }

                if let gestureText = gestureText {
                    Text(gestureText)
                        .font(.headline)
                        .foregroundColor(.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .background(Color.black.opacity(0.7))
                        .cornerRadius(10)
                }

                if isLocked {
                    HStack {
                        Button {
                            isLocked = false
                            showControls = true
                        } label: {
                            Image(systemName: "lock.fill")
                                .font(.title2)
                                .foregroundColor(.white)
                                .padding()
                                .background(Color.black.opacity(0.6))
                                .clipShape(Circle())
                        }
                        Spacer()
                    }
                    .padding()
                } else if showControls {
                    VStack {
                        // Top Bar
                        HStack {
                            Button { dismiss() } label: {
                                Image(systemName: "chevron.left")
                                    .font(.title3)
                                    .foregroundColor(.white)
                            }
                            Text(title)
                                .foregroundColor(.white)
                                .lineLimit(1)
                                .font(.subheadline)
                            Spacer()
                            Button("\(String(format: "%.2g", speeds[speedIndex]))x") {
                                speedIndex = (speedIndex + 1) % speeds.count
                                player?.rate = isPlaying ? speeds[speedIndex] : 0
                            }
                            .font(.caption.bold())
                            .foregroundColor(.white)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(Color.white.opacity(0.2))
                            .cornerRadius(6)
                        }
                        .padding()
                        .background(Color.black.opacity(0.5))

                        Spacer()

                        // Bottom Bar
                        VStack(spacing: 10) {
                            HStack {
                                Text(formatTime(currentTime)).font(.caption).foregroundColor(.white)
                                Slider(value: $currentTime, in: 0...max(duration, 1)) { editing in
                                    if !editing {
                                        player?.seek(to: CMTime(seconds: currentTime, preferredTimescale: 600))
                                    }
                                }
                                Text(formatTime(duration)).font(.caption).foregroundColor(.white)
                            }

                            HStack(spacing: 28) {
                                Button {
                                    isLocked = true
                                    showControls = false
                                } label: {
                                    Image(systemName: "lock.open").foregroundColor(.white)
                                }
                                Button { seek(by: -10) } label: {
                                    Image(systemName: "gobackward.10").font(.title3).foregroundColor(.white)
                                }
                                Button {
                                    if isPlaying {
                                        player?.pause()
                                    } else {
                                        player?.playImmediately(atRate: speeds[speedIndex])
                                    }
                                    isPlaying.toggle()
                                } label: {
                                    Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                                        .font(.title)
                                        .foregroundColor(.white)
                                }
                                Button { seek(by: 10) } label: {
                                    Image(systemName: "goforward.10").font(.title3).foregroundColor(.white)
                                }
                                Button { isAspectFill.toggle() } label: {
                                    Image(systemName: isAspectFill ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right")
                                        .foregroundColor(.white)
                                }
                            }
                        }
                        .padding()
                        .background(Color.black.opacity(0.5))
                    }
                }
            }
        }
        .onAppear { setupPlayer() }
        .onDisappear { saveAndCleanup() }
    }

    private func setupPlayer() {
        let p = AVPlayer(url: videoURL)
        self.player = p
        let saved = UserDefaults.standard.double(forKey: videoURL.lastPathComponent)
        if saved > 0 {
            p.seek(to: CMTime(seconds: saved, preferredTimescale: 600))
        }
        Task {
            if let dur = try? await p.currentItem?.asset.load(.duration) {
                await MainActor.run { duration = dur.seconds.isFinite ? dur.seconds : 1 }
            }
        }
        timeObserver = p.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 0.5, preferredTimescale: 600),
            queue: .main
        ) { time in
            currentTime = time.seconds
        }
        p.play()
    }

    private func saveAndCleanup() {
        UserDefaults.standard.set(currentTime, forKey: videoURL.lastPathComponent)
        if let obs = timeObserver { player?.removeTimeObserver(obs) }
        player?.pause()
        player = nil
    }

    private func seek(by seconds: Double) {
        guard let p = player else { return }
        let target = min(max(p.currentTime().seconds + seconds, 0), duration)
        p.seek(to: CMTime(seconds: target, preferredTimescale: 600))
    }

    private func showFeedback(_ text: String) {
        gestureText = text
    }

    private func formatTime(_ sec: Double) -> String {
        guard sec.isFinite else { return "00:00" }
        let s = Int(sec)
        return String(format: "%02d:%02d", s / 60, s % 60)
    }
}

struct Custom
