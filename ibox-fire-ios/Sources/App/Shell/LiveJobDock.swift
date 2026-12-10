import SwiftUI

struct LiveJobDock: View {
    let label: String
    var jobCount: Int = 1
    var onOpen: () -> Void
    var onStop: () -> Void
    var onStopAll: (() -> Void)? = nil

    var body: some View {
        HStack(spacing: 10) {
            Circle()
                .fill(Palette.liveAmber)
                .frame(width: 8, height: 8)
            Button(action: onOpen) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(label)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(Palette.textPrimary)
                        .lineLimit(1)
                    if jobCount > 1 {
                        Text("\(jobCount) 路运行中")
                            .font(.system(size: 10))
                            .foregroundStyle(Palette.textMuted)
                    }
                }
            }
            .buttonStyle(.plain)
            Spacer(minLength: 0)
            Button {
                Haptics.warn()
                onStop()
            } label: {
                Text("停止")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(Palette.danger)
            }
            .buttonStyle(.plain)
            if let onStopAll, jobCount > 1 {
                Button {
                    Haptics.warn()
                    onStopAll()
                } label: {
                    Text("全停")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(Palette.danger, in: Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(Palette.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .shadow(color: Color.black.opacity(0.08), radius: 8, y: 2)
        .padding(.horizontal, 20)
        .padding(.bottom, 8)
    }
}
