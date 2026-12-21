// Seat Selection JavaScript
let selectedSeats = [];
let priceNormal = 0; let priceVip = 0; let priceCouple = 0;

function initSeatMap(pN, pV, pC) {
    priceNormal = pN;
    priceVip = pV;
    priceCouple = pC;
    updateSummary();
}

function toggleSeat(seatId, seatType, element) {
    if (element.classList.contains('taken')) return;

    const index = selectedSeats.findIndex(s => s.id === seatId);
    if (index > -1) {
        selectedSeats.splice(index, 1);
        element.classList.remove('selected');
    } else {
        selectedSeats.push({ id: seatId, type: seatType, label: element.dataset.label });
        element.classList.add('selected');
    }
    updateSummary();
}

function getSeatPrice(type) {
    if (type === 'VIP') return priceVip;
    if (type === 'COUPLE') return priceCouple;
    return priceNormal;
}

function updateSummary() {
    const listEl = document.getElementById('selected-seats-list');
    const totalEl = document.getElementById('total-price');
    const countEl = document.getElementById('seat-count');
    const submitBtn = document.getElementById('submit-booking');
    const seatIdsInput = document.getElementById('seat-ids-input');

    if (!listEl) return;

    let total = 0;
    let html = '';
    selectedSeats.forEach(s => {
        const price = getSeatPrice(s.type);
        total += price;
        html += '<div class="booking-info-row"><span>' + s.label + ' (' + s.type + ')</span><span>' + formatPrice(price) + '</span></div>';
    });

    listEl.innerHTML = html || '<div style="color:var(--text-muted);font-size:0.85rem">Chưa chọn ghế</div>';
    totalEl.textContent = formatPrice(total);
    countEl.textContent = selectedSeats.length;

    if (submitBtn) submitBtn.disabled = selectedSeats.length === 0;
    const walkinBtn = document.getElementById('submit-walkin-booking');
    if (walkinBtn) walkinBtn.disabled = selectedSeats.length === 0;
    if (seatIdsInput) seatIdsInput.value = selectedSeats.map(s => s.id).join(',');
}

function formatPrice(amount) {
    return new Intl.NumberFormat('vi-VN').format(amount) + 'đ';
}

function submitSeatSelection() {
    if (selectedSeats.length === 0) { showToast('Vui lòng chọn ít nhất 1 ghế!', 'error'); return; }
    const form = document.getElementById('seat-form');
    // Clear old hidden inputs
    form.querySelectorAll('input[name="seatIds"]').forEach(el => el.remove());
    selectedSeats.forEach(s => {
        const input = document.createElement('input');
        input.type = 'hidden'; input.name = 'seatIds'; input.value = s.id;
        form.appendChild(input);
    });
    form.submit();
}

async function submitWalkInBooking() {
    if (selectedSeats.length === 0) { showToast('Vui lòng chọn ít nhất 1 ghế!', 'error'); return; }
    const showtimeId = document.querySelector('input[name="showtimeId"]').value;
    const paymentMethod = document.getElementById('walkin-payment-method').value;
    const seatIds = selectedSeats.map(s => s.id);

    try {
        const response = await fetch('/api/employee/orders/walk-in', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ showtimeId: parseInt(showtimeId), seatIds, paymentMethod })
        });
        const data = await response.json();

        if (response.ok) {
            window.location.href = '/employee/orders/' + data.orderId + '/receipt';
        } else {
            showToast('Lỗi: ' + data.error, 'error');
        }
    } catch (err) {
        showToast('Lỗi kết nối tới máy chủ!', 'error');
        console.error(err);
    }
}

