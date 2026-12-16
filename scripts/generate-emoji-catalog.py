"""Generate the offline Java and Swift catalogs from the pinned Unicode 15.1 test data.

Source: https://unicode.org/Public/emoji/15.1/emoji-test.txt
License: assets/licenses/UNICODE-LICENSE.txt. No artwork or fonts are bundled.
"""
import collections,json,pathlib,re,sys
root=pathlib.Path(__file__).resolve().parents[1]
groups=collections.OrderedDict()
for line in (root/'data/emoji/emoji-test-15.1.txt').read_text(encoding='utf-8').splitlines():
 if line.startswith('# group: '):
  group=line[9:];continue
 match=re.fullmatch(r'([0-9A-F ]+)\s*; fully-qualified\s*# .+? E[0-9.]+ (.+)',line)
 if match:
  emoji=''.join(chr(int(cp,16)) for cp in match[1].split())
  groups.setdefault(group,[]).append(emoji+'\t'+match[2]+'\n')
names=['Faces','People','Nature','Food','Travel','Activities','Objects','Symbols','Flags']
assert len(groups)==len(names)
blocks=[]
for records in groups.values():
 chunks=[];part=''
 for record in records:
  if len((part+record).encode('utf-8'))>8000:chunks.append(part);part=''
  part+=record
 if part:chunks.append(part)
 blocks.append('        {'+',\n         '.join(json.dumps(c,ensure_ascii=False) for c in chunks)+'}')
source='''package com.emili.adaptivekeyboard;
import java.util.*;
/** Generated Unicode Emoji 15.1, fully-qualified entries in CLDR order.
 * Regenerate with scripts/generate-emoji-catalog.py; see UNICODE-LICENSE.txt. */
public final class EmojiCatalog {
    public static final String[] NAMES={NAMES};
    private static final String[][] CHUNKS={
BLOCKS
    };
    private static final String[][][] CACHE=new String[NAMES.length][][];
    private static synchronized String[][] entries(int category){
        int index=Math.max(0,Math.min(category,NAMES.length-1));
        if(CACHE[index]==null){
            StringBuilder data=new StringBuilder();for(String chunk:CHUNKS[index])data.append(chunk);
            String[] lines=data.toString().split("\\n");String[][] records=new String[lines.length][];
            for(int i=0;i<lines.length;i++)records[i]=lines[i].split("\\t",2);
            CACHE[index]=records;
        }
        return CACHE[index];
    }
    public static String[] words(int category){
        String[][] records=entries(category);String[] words=new String[records.length];
        for(int i=0;i<words.length;i++)words[i]=records[i][0];return words;
    }
    /** Small row descriptions; the Android adapter creates only visible views. */
    public static final class Row {
        public final int category;public final boolean heading;public final String[] words,labels;
        private Row(int category,boolean heading,String[] words,String[] labels){this.category=category;this.heading=heading;this.words=words;this.labels=labels;}
    }
    public static List<Row> rows(int columns){
        if(columns<1||columns>12)throw new IllegalArgumentException("Use 1-12 emoji columns");
        List<Row> rows=new ArrayList<>();
        for(int category=0;category<NAMES.length;category++){
            rows.add(new Row(category,true,new String[0],new String[0]));String[][] records=entries(category);
            for(int start=0;start<records.length;start+=columns){
                int count=Math.min(columns,records.length-start);String[] words=new String[count],labels=new String[count];
                for(int i=0;i<count;i++){words[i]=records[start+i][0];labels[i]=records[start+i][1];}
                rows.add(new Row(category,false,words,labels));
            }
        }
        return Collections.unmodifiableList(rows);
    }
}
'''.replace('{NAMES}','{'+','.join(json.dumps(n) for n in names)+'}').replace('BLOCKS',',\n'.join(blocks))
target=root/'src/com/emili/adaptivekeyboard/EmojiCatalog.java'
if '--check' in sys.argv:
 assert target.read_text(encoding='utf-8')==source,'Generated emoji catalog is stale'
else:target.write_text(source,encoding='utf-8')
print('Generated',sum(map(len,groups.values())),'fully-qualified emojis in',len(groups),'categories.')


# Bundle structured data rather than type-checking thousands of Swift literals.
search=json.loads((root/'data/emoji/cldr-search-46.json').read_text(encoding='utf-8'))['terms']
records=[]
for category in groups.values():
 entries=[]
 for record in category:
  value,label=record.rstrip('\n').split('\t',1)
  entries.append({'value':value,'label':label,'keywords':search.get(value.replace('\ufe0f',''),{})})
 records.append(entries)
swift=r'''import Foundation

/// Generated Unicode Emoji 15.1; see assets/licenses/UNICODE-LICENSE.txt.
/// The grid reads only emoji-grid.json (values and labels). The multilingual
/// keywords are searched in place in emoji-search.txt, which is folded when it is
/// generated and memory-mapped here, so searching adds almost nothing to the
/// keyboard extension's footprint (9 Dec 2026: building an in-memory index added
/// 15-20 MB and pushed the keyboard to 67 MB, next to iOS's kill limit).
enum EmojiCatalog {
    struct Entry: Decodable {
        let value: String; let label: String
        init(value: String, label: String) { self.value = value; self.label = label }
        init(from decoder: Decoder) throws {
            var pair = try decoder.unkeyedContainer()
            value = try pair.decode(String.self); label = try pair.decode(String.self)
        }
    }
    private final class ResourceAnchor: NSObject {}
    static let names = ["Faces","People","Nature","Food","Travel","Activities","Objects","Symbols","Flags"]
    static let groups: [[Entry]] = loadGroups()
    static func loadGroups() -> [[Entry]] {
        let bundle = Bundle(for: ResourceAnchor.self)
        guard let url = bundle.url(forResource: "emoji-grid", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let groups = try? JSONDecoder().decode([[Entry]].self, from: data) else { return [] }
        return groups
    }
    /// One folded line of label and keywords per entry, in grid order, read from the mapped file.
    final class SearchIndex {
        let entries: [Entry]
        /// Byte ranges of the lines in `data`; the bytes themselves stay in the mapped file.
        private let lines: [Range<Int>]
        private let data: Data
        private static weak var cached: SearchIndex?
        static func shared() -> SearchIndex {
            if let cached { return cached }
            let index = SearchIndex(); cached = index; return index
        }
        var lineCount: Int { lines.count }
        private init() {
            let entries = Array(EmojiCatalog.groups.joined())
            let bundle = Bundle(for: ResourceAnchor.self)
            var data = Data(), lines: [Range<Int>] = []
            if let url = bundle.url(forResource: "emoji-search", withExtension: "txt"),
               let mapped = try? Data(contentsOf: url, options: .alwaysMapped) {
                data = mapped
                lines.reserveCapacity(entries.count)
                mapped.withUnsafeBytes { (raw: UnsafeRawBufferPointer) in
                    var start = 0
                    for (offset, byte) in raw.enumerated() where byte == 0x0A { lines.append(start..<offset); start = offset + 1 }
                    if start < raw.count { lines.append(start..<raw.count) }
                }
            }
            // A stale or missing keyword file falls back to labels only.
            if lines.count != entries.count {
                data = Data(entries.map { AMKCore.fold($0.label) }.joined(separator: "\n").utf8)
                lines = []; var start = 0
                for label in entries.map({ AMKCore.fold($0.label) }) { let end = start + label.utf8.count; lines.append(start..<end); start = end + 1 }
            }
            self.entries = entries; self.lines = lines; self.data = data
        }
        func search(_ query: String) -> [Entry] {
            let words = AMKCore.fold(query).split(whereSeparator: \.isWhitespace).map(String.init)
            guard !words.isEmpty else { return [] }
            let needles = words.map { Array($0.utf8) }
            return data.withUnsafeBytes { (raw: UnsafeRawBufferPointer) -> [Entry] in
                guard let base = raw.baseAddress else { return [] }
                return entries.indices.filter { index in
                    let line = lines[index]
                    return words.indices.allSatisfy { w in
                        entries[index].value == words[w] || needles[w].withUnsafeBytes { needle in
                            memmem(base + line.lowerBound, line.count, needle.baseAddress, needle.count) != nil
                        }
                    }
                }.map { entries[$0] }
            }
        }
    }
    static func search(_ query: String) -> [Entry] { SearchIndex.shared().search(query) }
}

/// The process footprint that iOS compares with the keyboard extension limit.
enum MemoryFootprint {
    /// Decoding the emoji grid data may add at most this much.
    static let emojiDataBudgetMegabytes = 4.0
    /// Opening emoji, including the rendered glyphs, may add at most this much.
    /// The whole extension should stay under about 40 MB on a device.
    static let emojiOpenBudgetMegabytes = 12.0
    static func megabytes() -> Double? {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<integer_t>.size)
        let result = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return result == KERN_SUCCESS ? Double(info.phys_footprint) / 1_048_576 : nil
    }
}
'''
# iOS keyboard extensions are killed above roughly 48-70 MB, so the grid file
# stays small and the keywords live in a plain-text file read only on search.
# Android keeps reading emoji-catalog.json.
grid=[[[entry['value'],entry['label']] for entry in group] for group in records]
sys.path.insert(0,str(root/'scripts'));from lookup_model import fold
def search_line(entry):
 # Folded here (same fold as AMKCore.fold) so iOS searches the mapped file without copying it.
 return fold(' '.join(' '.join([entry['label'],*entry['keywords'].values()]).split()))
search_text=''.join(search_line(entry)+'\n' for group in records for entry in group)
outputs={root/'ios/Shared/EmojiCatalog.swift':swift,
 root/'assets/emoji-catalog.json':json.dumps(records,ensure_ascii=False,separators=(',',':'))+'\n',
 root/'assets/emoji-grid.json':json.dumps(grid,ensure_ascii=False,separators=(',',':'))+'\n',
 root/'assets/emoji-search.txt':search_text}
for path,content in outputs.items():
 if '--check' in sys.argv:assert path.read_text(encoding='utf-8')==content,str(path)+' is stale'
 else:path.write_text(content,encoding='utf-8',newline='\n')
