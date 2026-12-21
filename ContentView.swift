import SwiftUI
import UniformTypeIdentifiers

struct LocalVideo: Identifiable, Hashable {
    let id = UUID()
    let name: String
    let url: URL
}

struct ContentView: View {
    @State private var videos: [LocalVideo] = []
    @State private var showPicker = false
    @State private var selectedVideo: LocalVideo?

    var body: some View {
        NavigationStack {
            Group {
                if videos.isEmpty {
                    VStack(spacing: 16) {
                        Image(systemName: "film.stack")
                            .font(.system(size: 48))
                            .foregroundColor(.gray)
                        Text("Koi video add nahi hai")
                            .foregroundColor(.gray)
                        Button("Files se Video Add Karein") {
                            showPicker = true
                        }
                        .buttonStyle(.borderedProminent)
                    }
                } else {
                    List(videos) { video in
                        Button {
                            selectedVideo = video
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "play.rectangle.fill")
                                    .font(.title2)
                                    .foregroundColor(.blue)
                                VStack(alignment: .leading) {
                                    Text(video.name)
                                        .foregroundColor(.white)
                                        .lineLimit(1)
                                    Text("Local File")
                                        .font(.caption)
                                        .foregroundColor(.gray)
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                    .listStyle(.plain)
                }
            }
            .navigationTitle("MyPlayer")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        showPicker = true
                    } label: {
                        Image(systemName: "plus")
                    }
                }
            }
            .fileImporter(
                isPresented: $showPicker,
                allowedContentTypes: [.movie, .mpeg4Movie, .video],
                allowsMultipleSelection: true
            ) { result in
                if case .success(let urls) = result {
                    for url in urls {
                        let gotAccess = url.startAccessingSecurityScopedResource()
                        if gotAccess {
                            let dest = copyToDocuments(url: url)
                            url.stopAccessingSecurityScopedResource()
                            if let dest = dest, !videos.contains(where: { $0.url == dest }) {
                                videos.append(LocalVideo(name: dest.lastPathComponent, url: dest))
                            }
                        }
                    }
                }
            }
            .onAppear {
                loadSavedVideos()
            }
            .fullScreenCover(item: $selectedVideo) { video in
                PlayerView(videoURL: video.url, title: video.name)
            }
        }
    }

    private func copyToDocuments(url: URL) -> URL? {
        let fm = FileManager.default
        guard let docs = fm.urls(for: .documentDirectory, in: .userDomainMask).first else { return nil }
        let dest = docs.appendingPathComponent(url.lastPathComponent)
        if fm.fileExists(atPath: dest.path) { return dest }
        try? fm.copyItem(at: url, to: dest)
        return dest
    }

    private func loadSavedVideos() {
        let fm = FileManager.default
        guard let docs = fm.urls(for: .documentDirectory, in: .userDomainMask).first,
              let files = try? fm.contentsOfDirectory(at: docs, includingPropertiesForKeys: nil) else { return }
        let exts = Set(["mp4", "mov", "m4v", "mkv", "avi"])
        videos = files
            .filter { exts.contains($0.pathExtension.lowercased()) }
            .map { LocalVideo(name: $0.lastPathComponent, url: $0) }
    }
}
