import UIKit

/// A continuous grid that creates cells only for visible emoji.
final class EmojiPicker: UIView, UICollectionViewDataSource, UICollectionViewDelegate {
    private let collection: UICollectionView
    private let foreground: UIColor
    private let onInsert: (String) -> Void
    private let preferences = AMKPreferences()
    private var recent: [EmojiCatalog.Entry] = []
    private var results: [EmojiCatalog.Entry]?
    private var scrollingToCategory = false
    // Loaded on the first search and released with this picker.
    private var searchIndex: EmojiCatalog.SearchIndex?
    var onCategoryChange: ((Int) -> Void)?
    func search(_ query: String) {
        if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { results = nil }
        else {
            let index = searchIndex ?? EmojiCatalog.SearchIndex.shared(); searchIndex = index
            results = index.search(query)
        }
        collection.reloadData(); collection.setContentOffset(.zero, animated: false)
    }
    /// Publishes the footprint after opening emoji so tests and Console can check the budget.
    @discardableResult func recordFootprint(since before: Double?) -> String? {
        guard let after = MemoryFootprint.megabytes() else { return nil }
        let added = before.map { after - $0 } ?? 0
        let summary = String(format: "footprint %.1f MB, emoji open +%.1f MB", after, added)
        collection.accessibilityValue = summary; return summary
    }
    private func entries(_ section: Int) -> [EmojiCatalog.Entry] {
        guard section >= 0 else { return [] }
        if let results { return section == 0 ? results : [] }
        if section == 0 { return recent }
        return EmojiCatalog.groups.indices.contains(section - 1) ? EmojiCatalog.groups[section - 1] : []
    }
    init(foreground: UIColor, onInsert: @escaping (String) -> Void) {
        self.foreground = foreground; self.onInsert = onInsert
        let layout = UICollectionViewFlowLayout()
        layout.minimumInteritemSpacing = 0; layout.minimumLineSpacing = 0
        layout.headerReferenceSize = CGSize(width: 1, height: 26)
        collection = UICollectionView(frame: .zero, collectionViewLayout: layout)
        super.init(frame: .zero)
        let saved = preferences.recentEmoji
        if !saved.isEmpty {
            let wanted = Set(saved)
            var found: [String: EmojiCatalog.Entry] = [:]
            for entry in EmojiCatalog.groups.joined() where wanted.contains(entry.value) { found[entry.value] = entry }
            recent = saved.compactMap { found[$0] }
        }
        collection.accessibilityIdentifier = "amk-emoji-grid"
        if recent.isEmpty { layout.headerReferenceSize.height = 44 }
        collection.backgroundColor = .clear; collection.dataSource = self; collection.delegate = self
        collection.register(UICollectionViewCell.self, forCellWithReuseIdentifier: "emoji")
        collection.register(UICollectionReusableView.self, forSupplementaryViewOfKind: UICollectionView.elementKindSectionHeader, withReuseIdentifier: "heading")
        collection.translatesAutoresizingMaskIntoConstraints = false; addSubview(collection)
        NSLayoutConstraint.activate([collection.leadingAnchor.constraint(equalTo: leadingAnchor), collection.trailingAnchor.constraint(equalTo: trailingAnchor), collection.topAnchor.constraint(equalTo: topAnchor), collection.bottomAnchor.constraint(equalTo: bottomAnchor)])
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    override func layoutSubviews() {
        super.layoutSubviews()
        if let layout = collection.collectionViewLayout as? UICollectionViewFlowLayout {
            let size = CGSize(width: max(1, floor(bounds.width / 6)), height: 54)
            if layout.itemSize != size { layout.itemSize = size; layout.invalidateLayout() }
        }
    }
    func show(category: Int) {
        if results != nil { results = nil; collection.reloadData() }
        guard (0...EmojiCatalog.groups.count).contains(category) else { return }
        collection.layoutIfNeeded()
        let index = IndexPath(item: 0, section: category)
        if let attributes = collection.collectionViewLayout.layoutAttributesForSupplementaryView(ofKind: UICollectionView.elementKindSectionHeader, at: index) {
            let maximum = max(0, collection.contentSize.height - collection.bounds.height)
            let offset = CGPoint(x: 0, y: min(maximum, attributes.frame.minY))
            scrollingToCategory = collection.contentOffset != offset
            collection.setContentOffset(offset, animated: scrollingToCategory)
        }
    }
    func scrollViewWillBeginDragging(_ scrollView: UIScrollView) { scrollingToCategory = false }
    func scrollViewDidEndScrollingAnimation(_ scrollView: UIScrollView) { scrollingToCategory = false }
    func scrollViewDidScroll(_ scrollView: UIScrollView) {
        guard let onCategoryChange, results == nil, !scrollingToCategory,
              collection.bounds.height > 0 else { return }
        let top = collection.contentOffset.y + collection.adjustedContentInset.top
        let layout = collection.collectionViewLayout
        var category = 0
        for section in 1..<collection.numberOfSections {
            let index = IndexPath(item: 0, section: section)
            guard let header = layout.layoutAttributesForSupplementaryView(ofKind: UICollectionView.elementKindSectionHeader, at: index),
                  header.frame.minY <= top + 0.5 else { break }
            category = section
        }
        onCategoryChange(category)
    }
    func numberOfSections(in collectionView: UICollectionView) -> Int { results == nil ? EmojiCatalog.groups.count + 1 : 1 }
    func collectionView(_ collectionView: UICollectionView, numberOfItemsInSection section: Int) -> Int { entries(section).count }
    func collectionView(_ collectionView: UICollectionView, cellForItemAt indexPath: IndexPath) -> UICollectionViewCell {
        let cell = collectionView.dequeueReusableCell(withReuseIdentifier: "emoji", for: indexPath)
        let label = (cell.contentView.viewWithTag(1) as? UILabel) ?? UILabel()
        if label.superview == nil { label.tag = 1; label.textAlignment = .center; label.font = .systemFont(ofSize: 34); label.autoresizingMask = [.flexibleWidth, .flexibleHeight]; cell.contentView.addSubview(label) }
        label.frame = cell.contentView.bounds
        let items = entries(indexPath.section)
        guard items.indices.contains(indexPath.item) else { label.text = nil; cell.isAccessibilityElement = false; return cell }
        let entry = items[indexPath.item]
        label.text = entry.value; cell.isAccessibilityElement = true
        cell.accessibilityLabel = entry.label; cell.accessibilityTraits = .button
        cell.accessibilityIdentifier = "amk-emoji-" + entry.value
        return cell
    }
    func collectionView(_ collectionView: UICollectionView, viewForSupplementaryElementOfKind kind: String, at indexPath: IndexPath) -> UICollectionReusableView {
        let view = collectionView.dequeueReusableSupplementaryView(ofKind: kind, withReuseIdentifier: "heading", for: indexPath)
        let label = (view.viewWithTag(1) as? UILabel) ?? UILabel()
        if label.superview == nil { label.tag = 1; label.font = .systemFont(ofSize: 12); label.autoresizingMask = [.flexibleWidth, .flexibleHeight]; view.addSubview(label) }
        label.frame = view.bounds; label.numberOfLines = 2
        let icon = (view.viewWithTag(2) as? UIImageView) ?? UIImageView(image: KeyboardAppearance.recentClock())
        if icon.superview == nil { icon.tag = 2; view.addSubview(icon) }
        icon.frame = CGRect(x: 0, y: (view.bounds.height - 24) / 2, width: 24, height: 24)
        icon.tintColor = foreground
        let isRecent = results == nil && indexPath.section == 0
        icon.isHidden = !isRecent
        icon.isAccessibilityElement = isRecent; icon.accessibilityLabel = DeviceText.text("Recently used")
        label.textColor = foreground
        if let results {
            label.text = DeviceText.text(results.isEmpty ? "No emoji found" : "Search results")
        } else if isRecent {
            label.frame = view.bounds.inset(by: UIEdgeInsets(top: 0, left: 30, bottom: 0, right: 0))
            label.text = recent.isEmpty ? DeviceText.text("Your recently used emoji appear here") : nil
        } else {
            let index = indexPath.section - 1
            label.text = EmojiCatalog.names.indices.contains(index) ? DeviceText.text(EmojiCatalog.names[index]) : nil
        }
        return view
    }
    func collectionView(_ collectionView: UICollectionView, didSelectItemAt indexPath: IndexPath) {
        let items = entries(indexPath.section)
        guard items.indices.contains(indexPath.item) else { return }
        let entry = items[indexPath.item]
        preferences.recordEmoji(entry.value); onInsert(entry.value)
    }
}
