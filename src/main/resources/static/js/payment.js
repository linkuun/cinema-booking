// === Trang thanh toán QR (payOS) ===
// Luồng: tải trang -> POST /api/bookings/{id}/payos-link (lấy chuỗi QR) -> vẽ QR ngay trên trang ->
// hỏi GET /api/bookings/{id}/payment-status mỗi vài giây -> khi đã thanh toán chuyển sang trang thành công.
// Trang này không tự quyết định đã thanh toán: kết quả luôn do máy chủ xác nhận với payOS.

const POLL_INTERVAL_MS = 3000;

let countdownInterval;
let pollTimer;
let remainingTime = REMAINING_SECONDS;
let busy = false;
let polling = false;
let finished = false;

const $ = (id) => document.getElementById(id);

function formatTime(seconds) {
    const m = Math.floor(seconds / 60);
    const s = seconds % 60;
    return String(m).padStart(2, '0') + ':' + String(s).padStart(2, '0');
}

// === Đồng hồ đếm ngược ===
function startCountdown() {
    const timerEl = $('countdown-timer');
    if (!timerEl) return;
    timerEl.textContent = formatTime(Math.max(remainingTime, 0));

    countdownInterval = setInterval(() => {
        remainingTime--;

        if (remainingTime <= 0) {
            clearInterval(countdownInterval);
            timerEl.textContent = '00:00';
            timerEl.style.color = '#D46A57';
            handleTimeout();
            return;
        }

        timerEl.textContent = formatTime(remainingTime);

        if (remainingTime <= 60) {
            timerEl.style.color = '#D46A57';
            timerEl.style.animation = 'pay-pulse 1s ease-in-out infinite';
        } else if (remainingTime <= 120) {
            timerEl.style.color = '#E1A847';
        }
    }, 1000);
}

// === Gọi API (JSON) ===
async function callApi(method, url) {
    const response = await fetch(url, { method: method, headers: { 'Content-Type': 'application/json' } });
    const text = await response.text();
    try {
        return JSON.parse(text);
    } catch (e) {
        // Máy chủ trả trang HTML (lỗi) thay vì JSON: báo rõ thay vì "lỗi kết nối" chung chung
        console.error('Phản hồi không phải JSON từ', url, 'HTTP', response.status, text.slice(0, 200));
        return { success: false, message: 'Máy chủ trả về dữ liệu không hợp lệ (HTTP ' + response.status + ').' };
    }
}

// Nối thông báo với chi tiết kỹ thuật (máy chủ chỉ gửi chi tiết ở profile dev)
function describe(data, fallback) {
    const base = (data && data.message) || fallback;
    return data && data.detail ? base + ' [' + data.detail + ']' : base;
}

// === Thông báo lỗi ngay trên trang ===
function showError(message) {
    const box = $('pay-error');
    if (!box) return;
    box.querySelector('span').textContent = message;
    box.hidden = false;
}

function hideError() {
    const box = $('pay-error');
    if (box) box.hidden = true;
}

// === Điều hướng khi đã có kết quả ===
function goTo(url) {
    finished = true;
    clearInterval(countdownInterval);
    clearInterval(pollTimer);
    window.location.href = url;
}

function handleStatus(status, message) {
    switch (status) {
        case 'PAID':
            goTo('/booking/success/' + ORDER_ID);
            break;
        case 'EXPIRED':
            goTo('/booking/expired');
            break;
        case 'PAID_BUT_EXPIRED':
            goTo('/booking/expired?paid=1&orderId=' + ORDER_ID);
            break;
        case 'UNDERPAID':
            showError(message || 'Số tiền chuyển chưa đủ. Vui lòng chuyển đúng số tiền.');
            break;
        default:
            hideError();
    }
}

// === Hỏi trạng thái thanh toán ===
async function checkStatus() {
    if (finished || polling) return;
    polling = true;
    try {
        const data = await callApi('GET', '/api/bookings/' + ORDER_ID + '/payment-status');
        if (data.success) {
            handleStatus(data.status, data.message);
        } else {
            console.error('payment-status lỗi:', data);
            showError(describe(data, 'Không cập nhật được trạng thái thanh toán.'));
        }
    } catch (e) {
        // lỗi mạng tạm thời: lần hỏi sau sẽ thử lại
    } finally {
        polling = false;
    }
}

function startPolling() {
    pollTimer = setInterval(checkStatus, POLL_INTERVAL_MS);
}

// === Hiển thị mã QR ===
function renderQr(content, checkoutUrl) {
    const box = $('qr-box');
    box.innerHTML = '';
    if (typeof QRCode === 'undefined') {
        box.innerHTML = '<span class="pay-qr-loading">Không tải được thư viện QR. Hãy bấm "Mở trang thanh toán".</span>';
        return;
    }
    new QRCode(box, {
        text: content,
        width: 200,
        height: 200,
        colorDark: '#0F1A12',
        colorLight: '#FFFFFF',
        correctLevel: QRCode.CorrectLevel.M
    });
    const checkoutBtn = $('btn-checkout');
    if (checkoutBtn && checkoutUrl) {
        checkoutBtn.href = checkoutUrl;
        checkoutBtn.hidden = false;
    }
}

async function loadQr() {
    if (!$('qr-box')) return; // bố cục "chưa thành công" hoặc chưa cấu hình payOS: không có QR
    try {
        const data = await callApi('POST', '/api/bookings/' + ORDER_ID + '/payos-link');
        if (!data.success) {
            $('qr-box').innerHTML = '';
            showError(describe(data, 'Không tạo được mã thanh toán. Vui lòng thử lại.'));
            return;
        }
        if (data.paid) {
            goTo('/booking/success/' + ORDER_ID);
            return;
        }
        renderQr(data.qrCode, data.checkoutUrl);
        startPolling();
    } catch (e) {
        $('qr-box').innerHTML = '';
        showError('Lỗi kết nối. Vui lòng tải lại trang.');
    }
}

// === Hết giờ: kiểm tra lần cuối, hủy đơn, kiểm tra lại (bắt trường hợp trả tiền sát giờ) ===
async function handleTimeout() {
    if (finished) return;
    finished = true;
    clearInterval(pollTimer);
    try {
        let data = await callApi('GET', '/api/bookings/' + ORDER_ID + '/payment-status');
        if (data.success && data.status === 'PAID') {
            window.location.href = '/booking/success/' + ORDER_ID;
            return;
        }
        await callApi('POST', '/api/bookings/' + ORDER_ID + '/cancel');
        data = await callApi('GET', '/api/bookings/' + ORDER_ID + '/payment-status');
        if (data.success && data.status === 'PAID_BUT_EXPIRED') {
            window.location.href = '/booking/expired?paid=1&orderId=' + ORDER_ID;
            return;
        }
    } catch (e) {
        // bỏ qua: tiến trình nền cũng sẽ hủy đơn quá hạn
    }
    window.location.href = '/booking/expired';
}

// === Thanh toán thử (chỉ có nút này khi payment.mock.enabled=true, dùng lúc dev) ===
async function payWithMock() {
    if (busy) return;
    hideError();
    busy = true;
    try {
        const data = await callApi('POST', '/api/bookings/' + ORDER_ID + '/confirm-payment');
        if (data.success) {
            goTo('/booking/success/' + ORDER_ID);
            return;
        }
        showError(data.message || 'Không thể xác nhận thanh toán.');
    } catch (e) {
        showError('Lỗi kết nối. Vui lòng thử lại.');
    }
    busy = false;
}

// === Hủy đơn ===
async function cancelPayment() {
    if (busy) return;
    if (!confirm('Bạn có chắc muốn hủy đơn hàng? Ghế đã chọn sẽ được trả lại.')) return;

    busy = true;
    finished = true;
    clearInterval(pollTimer);
    clearInterval(countdownInterval);
    try {
        const data = await callApi('POST', '/api/bookings/' + ORDER_ID + '/cancel');
        if (!data.success) {
            // Hủy thất bại: giữ nguyên trang, báo lỗi và cho phép thử lại
            busy = false;
            finished = false;
            startCountdown();
            if ($('qr-box')) startPolling();
            showError(describe(data, 'Không hủy được đơn hàng. Vui lòng thử lại.'));
            return;
        }
    } catch (e) {
        busy = false;
        finished = false;
        startCountdown();
        if ($('qr-box')) startPolling();
        showError('Lỗi kết nối. Vui lòng thử lại.');
        return;
    }
    window.location.href = '/';
}

// === Quay lại bằng nút Back: nạp lại để trạng thái đơn và đồng hồ đúng ===
window.addEventListener('pageshow', (event) => {
    if (event.persisted) window.location.reload();
});

document.addEventListener('DOMContentLoaded', () => {
    startCountdown();
    loadQr();
});
