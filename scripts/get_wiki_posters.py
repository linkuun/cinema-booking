import urllib.request
import re
import urllib.parse
import os

movies = {
    2: "Kẻ trộm mặt trăng 4",
    3: "Inside Out 2",
    4: "Dune: Hành tinh cát – Phần 2",
    5: "Lật mặt 7: Một điều ước",
    6: "Joker: Điên có đôi",
    7: "Venom: Kèo cuối",
    8: "Ma da (phim)",
    9: "Alien: Romulus",
    10: "Đẹp trai thấy sai sai",
    11: "Thám tử lừng danh Conan: Ngôi sao 5 cánh 1 triệu đô",
    12: "Mai (phim)",
    13: "Gia đình điệp viên: Mã Trắng",
    14: "Avatar: Dòng chảy của nước",
    15: "Oppenheimer (phim)",
    16: "Transformers: Quái thú trỗi dậy",
    17: "Lật mặt 6: Tấm vé định mệnh",
    18: "Bố già (phim 2021)",
    19: "Nhà bà Nữ",
    20: "Fast & Furious X"
}

sql_updates = []

for movie_id, title in movies.items():
    try:
        # Search API to get exact page title
        search_url = f"https://vi.wikipedia.org/w/api.php?action=query&list=search&srsearch={urllib.parse.quote(title)}&utf8=&format=json"
        req = urllib.request.Request(search_url, headers={'User-Agent': 'Mozilla/5.0'})
        res = urllib.request.urlopen(req).read().decode('utf-8')
        import json
        data = json.loads(res)
        
        if data['query']['search']:
            page_title = data['query']['search'][0]['title']
            page_url = f"https://vi.wikipedia.org/wiki/{urllib.parse.quote(page_title)}"
            
            req2 = urllib.request.Request(page_url, headers={'User-Agent': 'Mozilla/5.0'})
            html = urllib.request.urlopen(req2).read().decode('utf-8')
            
            # Extract first wikimedia jpg/png/webp
            match = re.search(r'(https://upload\.wikimedia\.org/wikipedia/vi/[^"]+\.(?:jpg|png|jpeg|webp))', html, re.IGNORECASE)
            if match:
                img_url = match.group(1)
                sql_updates.append(f"UPDATE movies SET poster_url = '{img_url}' WHERE id = {movie_id};")
                print(f"Found {title}: {img_url}")
            else:
                # Try english wikipedia if not found
                en_search = f"https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch={urllib.parse.quote(title)}&utf8=&format=json"
                req_en = urllib.request.Request(en_search, headers={'User-Agent': 'Mozilla/5.0'})
                res_en = urllib.request.urlopen(req_en).read().decode('utf-8')
                data_en = json.loads(res_en)
                if data_en['query']['search']:
                    page_title_en = data_en['query']['search'][0]['title']
                    page_url_en = f"https://en.wikipedia.org/wiki/{urllib.parse.quote(page_title_en)}"
                    req2_en = urllib.request.Request(page_url_en, headers={'User-Agent': 'Mozilla/5.0'})
                    html_en = urllib.request.urlopen(req2_en).read().decode('utf-8')
                    match_en = re.search(r'(https://upload\.wikimedia\.org/wikipedia/en/[^"]+\.(?:jpg|png|jpeg|webp))', html_en, re.IGNORECASE)
                    if match_en:
                        img_url_en = match_en.group(1)
                        sql_updates.append(f"UPDATE movies SET poster_url = '{img_url_en}' WHERE id = {movie_id};")
                        print(f"Found (EN) {title}: {img_url_en}")
                    else:
                        print(f"No image for {title}")
                else:
                    print(f"No image for {title}")
        else:
            print(f"Not found: {title}")
    except Exception as e:
        print(f"Error on {title}: {e}")

if sql_updates:
    with open('run_updates.sql', 'w', encoding='utf-8') as f:
        f.write('\n'.join(sql_updates))
    print("SQL script created.")
