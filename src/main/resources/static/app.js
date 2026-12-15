const state = {
    user: null,
    products: [],
    adminProducts: [],
    drivers: [],
    selectedCategory: 'All',
    shopMode: 'INSTANT',        // 'INSTANT' (Today) or 'PREBOOK' (Tomorrow)
    activeCartTab: 'INSTANT',   // 'INSTANT' or 'PREBOOK'
    instantCart: {},            // productId -> { productId, totalBaseUnits } (ONE merged row per product!)
    prebookCart: {},            // productId -> { productId, totalBaseUnits } (ONE merged row per product!)
    cardSelection: {},          // productId -> { packIdx: number, qty: number }
    alertProductIds: new Set(),
    settings: null,
    banners: [],
    pendingCheckout: false,
    pendingAlertProductId: null,
    loginPhonePending: null
};

async function api(url, opts = {}) {
    const headers = opts.body instanceof FormData
        ? { ...(opts.headers || {}) }
        : { 'Content-Type': 'application/json', ...(opts.headers || {}) };
    const res = await fetch(url, { credentials: 'same-origin', headers, ...opts });
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { data = text; }
    if (!res.ok) {
        throw new Error((data && data.error) ? data.error : `Request failed (${res.status})`);
    }
    return data;
}

function showToast(msg, isError = false) {
    const el = document.getElementById('toast');
    el.textContent = msg;
    el.className = 'toast' + (isError ? ' error' : '');
    clearTimeout(window._toastTimer);
    window._toastTimer = setTimeout(() => el.classList.add('hidden'), 4800);
}

// ============================================================================
// BOOTSTRAP & ROLE-BASED ROUTING (Customer vs Admin vs Fleet Driver)
// ============================================================================
async function initApp() {
    try {
        const [sessionRes, settings] = await Promise.all([
            api('/api/auth/me'),
            api('/api/settings')
        ]);
        state.settings = settings;
        state.user = sessionRes.authenticated ? sessionRes.user : null;

        applyRoleRouting();

        if (state.user && state.user.staff) {
            if (state.user.role === 'DELIVERY_DRIVER') {
                showAdminView('driver-deliveries');
            } else {
                showAdminView('overview');
            }
        } else {
            await Promise.all([loadBanners(), loadMyStockAlerts(), loadCustomerProducts()]);
            renderCartBadges();
            if (state.user && !state.user.profileCompleted) {
                openOnboardingStep();
            }
        }
    } catch (err) {
        showToast(err.message, true);
    }
}

function applyRoleRouting() {
    const custShell = document.getElementById('customerShell');
    const adminShell = document.getElementById('adminShell');

    if (state.user && state.user.staff) {
        custShell.classList.add('hidden');
        adminShell.classList.remove('hidden');

        document.getElementById('staffIdentityCard').innerHTML = `
            <strong>${escapeHtml(state.user.fullName || 'Team Member')}</strong>
            <span>${escapeHtml(state.user.roleLabel)} • ${escapeHtml(state.user.phone)}</span>
        `;

        const isDriver = state.user.role === 'DELIVERY_DRIVER';
        const isSuperAdmin = state.user.role === 'SUPER_ADMIN';

        // Fleet Drivers see ONLY My Deliveries + Payment History; Admins see operations sidebar
        document.getElementById('sideLinkDriverDeliveries').classList.toggle('hidden', !isDriver);
        document.getElementById('sideLinkDriverHistory').classList.toggle('hidden', !isDriver);

        document.getElementById('sideLinkOverview').classList.toggle('hidden', isDriver);
        document.getElementById('sideLinkCustomers').classList.toggle('hidden', isDriver);
        document.getElementById('sideLinkOrders').classList.toggle('hidden', isDriver);
        document.getElementById('sideLinkCatalogue').classList.toggle('hidden', isDriver);
        document.getElementById('sideLinkSettings').classList.toggle('hidden', isDriver);
        document.getElementById('sideLinkDelivery').classList.toggle('hidden', isDriver);
        document.getElementById('sideLinkTeam').classList.toggle('hidden', !isSuperAdmin);
        return;
    }

    adminShell.classList.add('hidden');
    custShell.classList.remove('hidden');

    const isLoggedIn = Boolean(state.user);
    document.getElementById('navMyOrders').classList.toggle('hidden', !isLoggedIn);
    document.getElementById('navMyAccount').classList.toggle('hidden', !isLoggedIn);

    const slot = document.getElementById('authHeaderSlot');
    if (isLoggedIn) {
        const firstName = (state.user.fullName || 'My Account').split(' ')[0];
        slot.innerHTML = `<button class="user-chip" onclick="showCustomerView('account')">👤 ${escapeHtml(firstName)}</button>`;
    } else {
        slot.innerHTML = `<button class="btn btn-primary" onclick="openAuthModal()">Sign In</button>`;
    }

    updateShopModeHeading();
}

// ============================================================================
// CUSTOMER VIEWS & LARGE PHOTO PRODUCT CARDS (Weight Brackets + 1..∞ Qty)
// ============================================================================
function showCustomerView(view) {
    if ((view === 'account' || view === 'orders') && !state.user) {
        openAuthModal();
        return;
    }
    document.querySelectorAll('.cview').forEach(v => v.classList.remove('active'));
    document.querySelectorAll('.nav-link').forEach(l => l.classList.remove('active'));
    document.getElementById('cview-' + view).classList.add('active');
    const navBtn = document.querySelector(`.nav-link[data-cview="${view}"]`);
    if (navBtn) navBtn.classList.add('active');

    if (view === 'account') renderAccountView();
    if (view === 'orders') loadCustomerOrders();
}

function setShopMode(mode) {
    state.shopMode = mode;
    document.querySelectorAll('.shop-mode-tab').forEach(b => {
        b.classList.toggle('active', b.dataset.shopmode === mode);
    });
    updateShopModeHeading();
    renderMoveToPrebookBanner();
    renderProductGrid();
}

function updateShopModeHeading() {
    const h = document.getElementById('shopHeading');
    const sub = document.getElementById('wholesaleNote');
    if (!h || !sub) return;
    const unit = state.settings && state.settings.wholesaleThresholdMode === 'ITEM_QUANTITY' ? 'packs' : 'kg';
    const minVal = state.settings ? state.settings.wholesaleMinOrderThreshold : 20;

    if (state.shopMode === 'INSTANT') {
        h.textContent = 'Fresh Harvest — Ready Today';
        sub.textContent = 'Select 250 g, 500 g, 1 kg, or 5 kg packs and any quantity. In-stock orders dispatch immediately after 100% payment.';
    } else {
        h.textContent = 'Pre-Book & Wholesale — For Tomorrow';
        sub.textContent = `Pre-book any weight combination or quantity. Wholesale discounts unlock on ${minVal}+ ${unit} — 50% advance today, remaining 50% via UPI or Cash (Admin Fleet).`;
    }
}

function renderMoveToPrebookBanner() {
    const el = document.getElementById('moveToPrebookBanner');
    const instantCount = countCartEntries(state.instantCart);
    if (state.shopMode === 'PREBOOK' && instantCount > 0) {
        el.classList.remove('hidden');
        el.innerHTML = `
            <span>You have <strong>${instantCount} pack(s)</strong> in Today's Instant Cart. Want to move them into Tomorrow's Pre-Book to combine for wholesale savings?</span>
            <button class="btn btn-sm btn-outline" onclick="moveInstantToPrebook()">Move Items to Tomorrow's Pre-Book</button>
        `;
    } else {
        el.classList.add('hidden');
    }
}

function moveInstantToPrebook() {
    for (const [pid, item] of Object.entries(state.instantCart)) {
        if (state.prebookCart[pid]) {
            state.prebookCart[pid].totalBaseUnits = roundQty3(state.prebookCart[pid].totalBaseUnits + item.totalBaseUnits);
        } else {
            state.prebookCart[pid] = { productId: item.productId, totalBaseUnits: item.totalBaseUnits };
        }
    }
    state.instantCart = {};
    renderCartBadges();
    renderMoveToPrebookBanner();
    renderProductGrid();
    showToast("Moved items into Tomorrow's Pre-Book Cart!");
}

async function loadBanners() {
    state.banners = await api('/api/cms/banners');
    document.getElementById('heroBanners').innerHTML = state.banners.map(b => `
        <div class="hero-card" style="background:${b.accentGradient || 'linear-gradient(135deg,#0f4c2e,#1e7a48)'}">
            <span class="hero-tag">${escapeHtml(b.badgeText || 'Fresh')}</span>
            <h2>${escapeHtml(b.title)}</h2>
            <p>${escapeHtml(b.subtitle)}</p>
        </div>
    `).join('');
}

async function loadMyStockAlerts() {
    try {
        const ids = await api('/api/stock-alerts/mine');
        state.alertProductIds = new Set(ids || []);
    } catch {
        state.alertProductIds = new Set();
    }
}

async function loadCustomerProducts() {
    state.products = await api('/api/products');
    const categories = ['All', ...new Set(state.products.map(p => p.category))];
    document.getElementById('categoryPills').innerHTML = categories.map(cat => `
        <button class="cat-pill ${state.selectedCategory === cat ? 'active' : ''}" onclick="selectCategory('${escapeJs(cat)}')">
            ${escapeHtml(cat)}
        </button>
    `).join('');
    renderMoveToPrebookBanner();
    renderProductGrid();
}

function selectCategory(cat) {
    state.selectedCategory = cat;
    loadCustomerProducts();
}

function getCardSelection(product) {
    if (!state.cardSelection[product.id]) {
        // Default to 1 kg / 1 piece / 1 bunch if present, else first pack
        const defaultIdx = Math.max(0, (product.packOptions || []).findIndex(opt => Number(opt.multiplier) === 1));
        state.cardSelection[product.id] = { packIdx: defaultIdx, qty: 1 };
    }
    const sel = state.cardSelection[product.id];
    const opts = product.packOptions || [];
    if (sel.packIdx >= opts.length) sel.packIdx = 0;
    return sel;
}

function selectCardPack(productId, packIdx) {
    const p = state.products.find(x => x.id === productId);
    if (!p) return;
    const sel = getCardSelection(p);
    sel.packIdx = packIdx;
    renderProductGrid();
}

function changeCardQty(productId, delta) {
    const p = state.products.find(x => x.id === productId);
    if (!p) return;
    const sel = getCardSelection(p);
    sel.qty = Math.max(1, (sel.qty || 1) + delta);
    renderProductGrid();
}

function setCardQtyDirect(productId, rawVal) {
    const p = state.products.find(x => x.id === productId);
    if (!p) return;
    const sel = getCardSelection(p);
    const parsed = parseInt(rawVal, 10);
    sel.qty = Number.isFinite(parsed) && parsed >= 1 ? parsed : 1;
    // Update live price display cleanly without losing input focus
    const pack = p.packOptions[sel.packIdx];
    const liveTotal = Math.round(Number(pack.price) * sel.qty);
    const totalBase = (Number(pack.multiplier) * sel.qty).toFixed(2).replace(/\.00$/, '');
    const unitShort = p.pricingUnit === 'KG' ? 'kg' : p.pricingUnit.toLowerCase() + (Number(totalBase) > 1 ? 's' : '');
    const priceEl = document.getElementById(`card-price-${productId}`);
    if (priceEl) {
        priceEl.innerHTML = `₹${liveTotal.toLocaleString('en-IN')}<small>${escapeHtml(pack.label)} × ${sel.qty} (${totalBase} ${unitShort})</small>`;
    }
}

function renderProductGrid() {
    const filtered = state.selectedCategory === 'All'
        ? state.products
        : state.products.filter(p => p.category === state.selectedCategory);

    document.getElementById('productGrid').innerHTML = filtered.map(p => {
        const avail = Number(p.availableUnits);
        const isOutToday = avail <= 0;
        const sel = getCardSelection(p);
        const packs = p.packOptions || [];
        const activePack = packs[sel.packIdx] || { multiplier: 1, label: p.packagingLabel, price: p.basePrice };
        const livePrice = Math.round(Number(activePack.price) * sel.qty);
        const totalBase = (Number(activePack.multiplier) * sel.qty).toFixed(2).replace(/\.00$/, '');
        const unitLabel = p.pricingUnit === 'KG' ? 'kg' : p.pricingUnit.toLowerCase();
        const availUnit = p.pricingUnit === 'KG' ? 'kg' : (p.pricingUnit === 'PIECE' ? 'pcs' : 'bunches');

        const photoUrl = p.imageUrl || '';
        const badgeHtml = state.shopMode === 'PREBOOK'
            ? (isOutToday
                ? '<span class="badge badge-blue prod-photo-badge">Fresh Farm Lot Tomorrow</span>'
                : '<span class="badge badge-green prod-photo-badge">Available Tomorrow</span>')
            : (isOutToday
                ? '<span class="badge badge-red prod-photo-badge">Out of Stock Today</span>'
                : (p.stockBadge === 'LOW_STOCK'
                    ? `<span class="badge badge-amber prod-photo-badge">Only ${avail} ${availUnit} left</span>`
                    : `<span class="badge badge-green prod-photo-badge">In Stock (${avail} ${availUnit})</span>`));

        const packPillsHtml = packs.map((opt, idx) => `
            <button type="button" class="pack-pill ${idx === sel.packIdx ? 'active' : ''}"
                    onclick="selectCardPack(${p.id}, ${idx})">
                ${escapeHtml(opt.label)}
            </button>
        `).join('');

        const inCartBase = getProductBaseQtyInCart(state.shopMode === 'PREBOOK' ? state.prebookCart : state.instantCart, p.id);
        const inCartFormatted = inCartBase > 0 ? formatBaseUnits(inCartBase, p.pricingUnit) : '';
        const alertSet = state.alertProductIds.has(p.id);

        let actionHtml;
        if (state.shopMode === 'INSTANT' && isOutToday) {
            const pbBase = getProductBaseQtyInCart(state.prebookCart, p.id);
            const pbFmt = pbBase > 0 ? formatBaseUnits(pbBase, p.pricingUnit) : '';
            actionHtml = `
                <div class="oos-actions">
                    <div class="oos-actions-row">
                        <button class="btn btn-primary" onclick="addSelectedToCart(${p.id}, 'PREBOOK')">
                            📅 ${pbFmt ? `Pre-Book More (${pbFmt} in cart)` : 'Pre-Book for Tomorrow'}
                        </button>
                        <button class="btn btn-outline" ${alertSet ? 'disabled' : ''} onclick="subscribeRestockAlert(${p.id})">
                            ${alertSet ? '✓ Alert Set' : '🔔 Notify Me'}
                        </button>
                    </div>
                </div>
            `;
        } else {
            const targetCart = state.shopMode === 'PREBOOK' ? 'PREBOOK' : 'INSTANT';
            const btnText = state.shopMode === 'PREBOOK'
                ? (inCartFormatted ? `+ Add (${inCartFormatted} in cart)` : '+ Add to Pre-Book')
                : (inCartFormatted ? `+ Add (${inCartFormatted} in cart)` : '+ Add to Cart');
            actionHtml = `
                <div class="card-cta-row">
                    <div class="qty-input-group" title="Enter any quantity (1 to ∞)">
                        <button type="button" onclick="changeCardQty(${p.id}, -1)">−</button>
                        <input type="number" min="1" step="1" value="${sel.qty}"
                               oninput="setCardQtyDirect(${p.id}, this.value)" />
                        <button type="button" onclick="changeCardQty(${p.id}, 1)">+</button>
                    </div>
                    <button class="btn btn-primary" onclick="addSelectedToCart(${p.id}, '${targetCart}')">${btnText}</button>
                </div>
            `;
        }

        return `
            <article class="product-card">
                <div class="prod-photo-wrap">
                    <img class="prod-photo" src="${escapeHtml(photoUrl)}" alt="${escapeHtml(p.name)}" loading="lazy"
                         onerror="this.style.display='none';this.parentElement.style.background='#e6f4ea';" />
                    <span class="prod-cat-chip">${escapeHtml(p.category)}</span>
                    ${badgeHtml}
                </div>
                <div class="prod-body">
                    <div>
                        <div class="prod-name">${escapeHtml(p.name)}</div>
                        <div class="prod-base-rate">Base Rate: ₹${Number(p.basePrice).toFixed(0)} / ${escapeHtml(p.packagingLabel)}</div>
                        <p class="prod-desc">${escapeHtml(p.description || '')}</p>
                    </div>

                    <div>
                        <div class="pack-selector-label">Choose Pack Size</div>
                        <div class="pack-pills">${packPillsHtml}</div>
                    </div>

                    <div class="prod-control-row">
                        <div class="prod-price" id="card-price-${p.id}">
                            ₹${livePrice.toLocaleString('en-IN')}
                            <small>${escapeHtml(activePack.label)} × ${sel.qty} (${totalBase} ${unitLabel})</small>
                        </div>
                    </div>
                    ${actionHtml}
                </div>
            </article>
        `;
    }).join('');
}

function roundQty3(n) {
    return Math.round(Number(n) * 1000) / 1000;
}

function formatBaseUnits(totalBase, pricingUnit) {
    const val = roundQty3(totalBase);
    if ((pricingUnit || 'KG').toUpperCase() === 'KG') {
        if (val < 1) return `${Math.round(val * 1000)} g`;
        return `${Number(val.toFixed(3))} kg`;
    }
    const plural = val !== 1;
    if ((pricingUnit || '').toUpperCase() === 'PIECE') return `${val} ${plural ? 'pieces' : 'piece'}`;
    if ((pricingUnit || '').toUpperCase() === 'BUNCH') return `${val} ${plural ? 'bunches' : 'bunch'}`;
    return `${val} units`;
}

function getProductBaseQtyInCart(cartMap, productId) {
    return cartMap[productId] ? Number(cartMap[productId].totalBaseUnits) : 0;
}

function addSelectedToCart(productId, targetMode) {
    const p = state.products.find(x => x.id === productId);
    if (!p) return;
    const sel = getCardSelection(p);
    const pack = (p.packOptions || [])[sel.packIdx];
    const qtyToAdd = Math.max(1, sel.qty || 1);
    const addedBase = roundQty3(Number(pack.multiplier) * qtyToAdd);

    const cartMap = targetMode === 'PREBOOK' ? state.prebookCart : state.instantCart;
    const alreadyBase = getProductBaseQtyInCart(cartMap, productId);
    const newTotalBase = roundQty3(alreadyBase + addedBase);

    if (targetMode === 'INSTANT') {
        const maxAvail = Number(p.availableUnits);
        if (newTotalBase > maxAvail + 0.0001) {
            showToast(`Only ${formatBaseUnits(maxAvail, p.pricingUnit)} available for Instant Delivery today. Use "Pre-Book & Wholesale (Tomorrow)" for larger quantities!`, true);
            return;
        }
    }

    // Merge into ONE single entry per product — zero duplicate rows!
    cartMap[productId] = {
        productId,
        totalBaseUnits: newTotalBase
    };

    sel.qty = 1;
    renderCartBadges();
    renderMoveToPrebookBanner();
    renderProductGrid();
    const totalFmt = formatBaseUnits(newTotalBase, p.pricingUnit);
    showToast(`${p.name} updated in ${targetMode === 'PREBOOK' ? "Tomorrow's Pre-Book" : "Today's Instant"} Cart — Total: ${totalFmt}`);
}

function stepMergedCartItem(cartMode, productId, direction) {
    const cartMap = cartMode === 'PREBOOK' ? state.prebookCart : state.instantCart;
    const entry = cartMap[productId];
    const p = state.products.find(x => x.id === productId);
    if (!entry || !p) return;

    // Step by 250g (0.25 kg) for KG produce, or 1 for pieces/bunches
    const step = (p.pricingUnit || 'KG').toUpperCase() === 'KG' ? 0.25 : 1;
    const nextBase = roundQty3(entry.totalBaseUnits + (direction * step));

    if (nextBase <= 0.0001) {
        delete cartMap[productId];
    } else {
        if (cartMode === 'INSTANT' && direction > 0 && nextBase > Number(p.availableUnits) + 0.0001) {
            showToast(`Maximum live stock (${formatBaseUnits(p.availableUnits, p.pricingUnit)}) reached for today.`, true);
            return;
        }
        entry.totalBaseUnits = nextBase;
    }

    renderCartBadges();
    renderMoveToPrebookBanner();
    renderProductGrid();
    renderCartDrawer();
}

function removeMergedCartItem(cartMode, productId) {
    const cartMap = cartMode === 'PREBOOK' ? state.prebookCart : state.instantCart;
    delete cartMap[productId];
    renderCartBadges();
    renderMoveToPrebookBanner();
    renderProductGrid();
    renderCartDrawer();
}

function countCartEntries(cartMap) {
    return Object.keys(cartMap).length;
}

function renderCartBadges() {
    const instCount = countCartEntries(state.instantCart);
    const pbCount = countCartEntries(state.prebookCart);
    document.getElementById('cartBadge').textContent = instCount + pbCount;
    const iEl = document.getElementById('instantTabCount');
    const pEl = document.getElementById('prebookTabCount');
    if (iEl) iEl.textContent = instCount;
    if (pEl) pEl.textContent = pbCount;
}

async function subscribeRestockAlert(productId) {
    if (!state.user) {
        state.pendingAlertProductId = productId;
        openAuthModal();
        return;
    }
    try {
        const res = await api(`/api/stock-alerts/${productId}`, { method: 'POST' });
        state.alertProductIds.add(productId);
        renderProductGrid();
        showToast(res.message || "We'll notify you on WhatsApp when stock arrives!");
    } catch (err) {
        showToast(err.message, true);
    }
}

// ============================================================================
// WIDE 2-TAB CART DRAWER (Today's Instant vs Tomorrow's Pre-Book)
// ============================================================================
function openCartDrawer(preferredTab = null) {
    const instCount = countCartEntries(state.instantCart);
    const pbCount = countCartEntries(state.prebookCart);

    if (preferredTab) state.activeCartTab = preferredTab;
    else if (state.shopMode === 'PREBOOK' && pbCount > 0) state.activeCartTab = 'PREBOOK';
    else if (instCount > 0) state.activeCartTab = 'INSTANT';
    else if (pbCount > 0) state.activeCartTab = 'PREBOOK';
    else state.activeCartTab = state.shopMode;

    document.getElementById('cartOverlay').classList.remove('hidden');
    document.getElementById('cartDrawer').classList.remove('hidden');
    syncCartTabUi();
    renderCartDrawer();
}

function closeCartDrawer() {
    document.getElementById('cartOverlay').classList.add('hidden');
    document.getElementById('cartDrawer').classList.add('hidden');
}

function switchCartTab(tab) {
    state.activeCartTab = tab;
    syncCartTabUi();
    renderCartDrawer();
}

function syncCartTabUi() {
    document.querySelectorAll('.cart-tab').forEach(b => {
        b.classList.toggle('active', b.dataset.carttab === state.activeCartTab);
    });
}

function getActiveCartMap() {
    return state.activeCartTab === 'PREBOOK' ? state.prebookCart : state.instantCart;
}

function renderCartDrawer() {
    renderCartBadges();
    const activeMap = getActiveCartMap();
    const entries = Object.entries(activeMap);
    const list = document.getElementById('cartItemsList');
    const controls = document.getElementById('cartCheckoutControls');
    const banner = document.getElementById('cartWholesaleBanner');
    const btn = document.getElementById('placeOrderBtn');

    if (!entries.length) {
        const emptyMsg = state.activeCartTab === 'INSTANT'
            ? "Your Today's Instant Cart is empty. Add in-stock produce for immediate delivery."
            : "Your Tomorrow's Pre-Book Cart is empty. Add any weight pack or bulk quantity for tomorrow.";
        list.innerHTML = `<p class="muted" style="text-align:center;padding:42px 12px;">${emptyMsg}</p>`;
        controls.classList.add('hidden');
        banner.classList.add('hidden');
        btn.disabled = true;
        btn.textContent = 'Add Items to Checkout';
        return;
    }

    list.innerHTML = entries.map(([, item]) => {
        const p = state.products.find(x => x.id === item.productId);
        if (!p) return '';
        const mergedLabel = formatBaseUnits(item.totalBaseUnits, p.pricingUnit);
        const lineTotal = Math.round(Number(p.basePrice) * Number(item.totalBaseUnits));
        const stepTitle = (p.pricingUnit || 'KG').toUpperCase() === 'KG' ? '±250 g' : '±1';
        return `
            <div class="cart-item-row">
                <div style="display:flex;align-items:center;gap:12px;">
                    <img class="admin-thumb" src="${escapeHtml(p.imageUrl || '')}" alt="" onerror="this.style.display='none'" />
                    <div>
                        <strong>${escapeHtml(p.name)}</strong>
                        <div class="muted">₹${Math.round(Number(p.basePrice))} / ${escapeHtml(p.packagingLabel)}</div>
                    </div>
                </div>
                <div style="display:flex;align-items:center;gap:12px;">
                    <div class="qty-stepper" title="Adjust (${stepTitle})">
                        <button onclick="stepMergedCartItem('${state.activeCartTab}', ${p.id}, -1)">−</button>
                        <span style="min-width:58px;">${escapeHtml(mergedLabel)}</span>
                        <button onclick="stepMergedCartItem('${state.activeCartTab}', ${p.id}, 1)">+</button>
                    </div>
                    <strong style="min-width:60px;text-align:right;">₹${lineTotal.toLocaleString('en-IN')}</strong>
                    <button class="icon-close" style="width:28px;height:28px;font-size:12px;" title="Remove item"
                            onclick="removeMergedCartItem('${state.activeCartTab}', ${p.id})">✕</button>
                </div>
            </div>
        `;
    }).join('');

    controls.classList.remove('hidden');
    btn.disabled = false;

    const addrBlock = document.getElementById('checkoutAddressBlock');
    const addrSel = document.getElementById('checkoutAddressSelect');
    if (state.user && state.user.addresses && state.user.addresses.length) {
        addrBlock.classList.remove('hidden');
        addrSel.innerHTML = state.user.addresses.map(a =>
            `<option value="${a.id}" ${a.defaultAddress ? 'selected' : ''}>
                ${escapeHtml(a.label)} — ${escapeHtml(a.area)}, ${escapeHtml(a.pincode)}
             </option>`
        ).join('');
    } else {
        addrBlock.classList.add('hidden');
    }

    document.getElementById('cartRuleNotice').innerHTML = state.activeCartTab === 'INSTANT'
        ? `<strong>⚡ Instant Delivery (Today)</strong><br/>100% payment now • Stock reserved instantly • Auto-dispatched to delivery partner.`
        : `<strong>📅 Next-Day Pre-Booking</strong><br/>Pay <strong>50% advance today</strong> (rounded to whole ₹). Once stock is ready, Admin assigns either our <strong>Own Fleet Driver</strong> (Cash on Delivery or UPI) or a <strong>Delivery Partner</strong> (pay remaining 50% via UPI or cancel for refund).`;

    refreshCartPreview();
}

async function refreshCartPreview() {
    const activeMap = getActiveCartMap();
    const items = Object.values(activeMap);
    if (!items.length) return;

    const isInstant = state.activeCartTab === 'INSTANT';
    const lines = items.map(it => {
        const p = state.products.find(x => x.id === it.productId);
        return {
            productId: it.productId,
            packMultiplier: it.totalBaseUnits,
            packLabel: p ? formatBaseUnits(it.totalBaseUnits, p.pricingUnit) : '',
            quantityUnits: 1
        };
    });

    try {
        const preview = await api('/api/pricing/preview', {
            method: 'POST',
            body: JSON.stringify({ items: lines })
        });

        const unit = preview.activeThresholdMode === 'ITEM_QUANTITY' ? 'packs' : 'kg';
        const val = preview.activeThresholdMode === 'ITEM_QUANTITY' ? preview.eligibleItemUnits : preview.eligibleWeightKg;
        const banner = document.getElementById('cartWholesaleBanner');
        banner.classList.remove('hidden');
        banner.innerHTML = Number(preview.discountPercent) > 0
            ? `🎉 <strong>${escapeHtml(preview.appliedRuleName)}</strong> applied — saving <strong>₹${Math.round(Number(preview.discountAmount))}</strong> (${preview.discountPercent}% off)!`
            : `Combined eligible cart: <strong>${val} ${unit}</strong>. Add ${Math.max(0, Number(preview.wholesaleMinOrderThreshold) - Number(val)).toFixed(2).replace(/\.00$/, '')} more ${unit} to unlock wholesale discounts.`;

        let deliveryFee = 0;
        let area = 'Kothrud', lat = null, lng = null;
        if (state.user && state.user.addresses && state.user.addresses.length) {
            const chosenId = Number(document.getElementById('checkoutAddressSelect').value);
            const addr = state.user.addresses.find(a => a.id === chosenId) || state.user.addresses[0];
            area = addr.area || 'Pune';
            lat = addr.latitude;
            lng = addr.longitude;
        }
        const qs = new URLSearchParams({ puneArea: area, weightKg: preview.totalWeightKg, includeInternal: 'false' });
        if (lat != null && lng != null) { qs.set('lat', lat); qs.set('lng', lng); }
        const quotes = await api('/api/delivery/quotes?' + qs.toString());
        const bestQuote = quotes.filter(q => q.serviceable).sort((a, b) => a.estimatedFeeInr - b.estimatedFeeInr)[0];

        if (isInstant) {
            deliveryFee = bestQuote ? Math.round(Number(bestQuote.estimatedFeeInr)) : 0;
        }

        const grandTotal = Math.round(Number(preview.netProductTotal) + deliveryFee);
        // Round 50% advance cleanly to whole rupees (no .50 fractions!)
        const payNow = isInstant ? grandTotal : Math.round(grandTotal * 0.5);
        const remaining = grandTotal - payNow;

        document.getElementById('cartTotalsBox').innerHTML = `
            <div class="tot-row"><span>Items Subtotal (${preview.totalWeightKg} kg)</span><span>₹${Math.round(Number(preview.subtotal))}</span></div>
            ${Number(preview.discountAmount) > 0 ? `<div class="tot-row" style="color:#15803d;"><span>Wholesale Discount (${preview.discountPercent}%)</span><span>-₹${Math.round(Number(preview.discountAmount))}</span></div>` : ''}
            <div class="tot-row">
                <span>Delivery</span>
                <span>${isInstant
                    ? '₹' + deliveryFee
                    : (bestQuote ? `Decided by Hub (Partner est. ₹${Math.round(bestQuote.estimatedFeeInr)})` : 'Decided by Hub (Fleet / Partner)')}</span>
            </div>
            <div class="tot-row grand"><span>Product Total${isInstant ? ' (incl. delivery)' : ''}</span><span>₹${grandTotal}</span></div>
            <div class="tot-row highlight"><span>${isInstant ? 'Pay Now (100%)' : 'Pay Now (50% Advance)'}</span><span>₹${payNow}</span></div>
            ${remaining > 0 ? `<div class="tot-row muted"><span>Remaining 50% (After Stock Confirm)</span><span>₹${remaining}</span></div>` : ''}
        `;

        const btn = document.getElementById('placeOrderBtn');
        if (!state.user) {
            btn.textContent = `Sign In with WhatsApp to Checkout (₹${payNow})`;
        } else if (!state.user.profileCompleted) {
            btn.textContent = `Complete Delivery Profile to Checkout`;
        } else {
            btn.textContent = isInstant
                ? `Pay ₹${payNow} & Place Instant Order`
                : `Pay ₹${payNow} (50% Advance) & Pre-Book`;
        }
    } catch (err) {
        showToast(err.message, true);
    }
}

async function handleCheckoutClick() {
    if (!state.user) {
        state.pendingCheckout = true;
        closeCartDrawer();
        openAuthModal();
        return;
    }
    if (!state.user.profileCompleted) {
        state.pendingCheckout = true;
        closeCartDrawer();
        openOnboardingStep();
        return;
    }

    const isInstant = state.activeCartTab === 'INSTANT';
    const items = Object.values(getActiveCartMap());
    const addressId = Number(document.getElementById('checkoutAddressSelect').value) || null;

    try {
        const order = await api('/api/orders', {
            method: 'POST',
            body: JSON.stringify({
                addressId,
                orderType: isInstant ? 'INSTANT' : 'WHOLESALE_NEXT_DAY',
                items: items.map(it => {
                    const p = state.products.find(x => x.id === it.productId);
                    return {
                        productId: it.productId,
                        packMultiplier: it.totalBaseUnits,
                        packLabel: p ? formatBaseUnits(it.totalBaseUnits, p.pricingUnit) : '',
                        quantityUnits: 1
                    };
                })
            })
        });
        if (isInstant) state.instantCart = {};
        else state.prebookCart = {};

        renderCartBadges();
        closeCartDrawer();
        showToast(`Order ${order.orderNumber} placed successfully!`);
        await loadCustomerProducts();
        showCustomerView('orders');
    } catch (err) {
        showToast(err.message, true);
    }
}

// ============================================================================
// WHATSAPP OTP SIGN IN & WIDE ONBOARDING
// ============================================================================
function openAuthModal() {
    document.getElementById('authModal').classList.remove('hidden');
    document.getElementById('authModalDialog').className = 'modal-dialog modal-sm';
    document.getElementById('authCloseBtn').classList.remove('hidden');
    document.getElementById('authModalTitle').textContent = 'Sign In to ExoticFresh';
    document.getElementById('authStepPhone').classList.remove('hidden');
    document.getElementById('authStepOtp').classList.add('hidden');
    document.getElementById('authStepOnboard').classList.add('hidden');
    setTimeout(() => document.getElementById('loginPhoneInput').focus(), 50);
}

function openOnboardingStep() {
    document.getElementById('authModal').classList.remove('hidden');
    document.getElementById('authModalDialog').className = 'modal-dialog modal-lg';
    document.getElementById('authModalTitle').textContent = 'Complete Your Delivery Profile';
    document.getElementById('authStepPhone').classList.add('hidden');
    document.getElementById('authStepOtp').classList.add('hidden');
    document.getElementById('authStepOnboard').classList.remove('hidden');
}

function closeAuthModal() {
    document.getElementById('authModal').classList.add('hidden');
    state.pendingCheckout = false;
    state.pendingAlertProductId = null;
}

function backToPhoneStep() {
    document.getElementById('authStepOtp').classList.add('hidden');
    document.getElementById('authStepPhone').classList.remove('hidden');
}

async function submitPhoneForOtp(e) {
    e.preventDefault();
    const raw = document.getElementById('loginPhoneInput').value.trim();
    const btn = document.getElementById('sendOtpBtn');
    btn.disabled = true;
    try {
        const res = await api('/api/auth/otp/request', {
            method: 'POST',
            body: JSON.stringify({ phone: raw })
        });
        state.loginPhonePending = res.phone;
        document.getElementById('otpMaskedPhone').textContent = res.maskedPhone;
        document.getElementById('loginOtpInput').value = '';
        document.getElementById('authStepPhone').classList.add('hidden');
        document.getElementById('authStepOtp').classList.remove('hidden');
        document.getElementById('authModalTitle').textContent = 'Verify WhatsApp Number';
        showToast('Verification code sent to your WhatsApp.');
        setTimeout(() => document.getElementById('loginOtpInput').focus(), 50);
    } catch (err) {
        showToast(err.message, true);
    } finally {
        btn.disabled = false;
    }
}

async function resendOtp() {
    if (!state.loginPhonePending) return;
    try {
        await api('/api/auth/otp/request', {
            method: 'POST',
            body: JSON.stringify({ phone: state.loginPhonePending })
        });
        showToast('A fresh verification code has been sent to your WhatsApp.');
    } catch (err) {
        showToast(err.message, true);
    }
}

async function submitOtpVerify(e) {
    e.preventDefault();
    const otp = document.getElementById('loginOtpInput').value.trim();
    const btn = document.getElementById('verifyOtpBtn');
    btn.disabled = true;
    try {
        const sessionUser = await api('/api/auth/otp/verify', {
            method: 'POST',
            body: JSON.stringify({ phone: state.loginPhonePending, otp })
        });
        state.user = sessionUser;
        applyRoleRouting();

        if (sessionUser.staff) {
            closeAuthModal();
            showToast(`Welcome back, ${sessionUser.fullName}!`);
            if (sessionUser.role === 'DELIVERY_DRIVER') showAdminView('driver-deliveries');
            else showAdminView('overview');
            return;
        }

        await loadMyStockAlerts();

        if (!sessionUser.profileCompleted) {
            openOnboardingStep();
            return;
        }

        const resumeCart = state.pendingCheckout;
        const alertPid = state.pendingAlertProductId;
        closeAuthModal();
        showToast(`Welcome back, ${sessionUser.fullName}!`);
        renderProductGrid();
        if (alertPid) await subscribeRestockAlert(alertPid);
        if (resumeCart) openCartDrawer();
    } catch (err) {
        showToast(err.message, true);
    } finally {
        btn.disabled = false;
    }
}

async function submitOnboarding(e) {
    e.preventDefault();
    try {
        const updated = await api('/api/auth/onboarding', {
            method: 'POST',
            body: JSON.stringify({
                fullName: document.getElementById('obName').value,
                email: document.getElementById('obEmail').value,
                addressLabel: document.getElementById('obLabel').value,
                area: document.getElementById('obArea').value,
                pincode: document.getElementById('obPincode').value,
                addressLine: document.getElementById('obAddressLine').value,
                landmark: document.getElementById('obLandmark').value,
                googleMapsLink: document.getElementById('obMapsLink').value,
                latitude: parseNullableFloat(document.getElementById('obLat').value),
                longitude: parseNullableFloat(document.getElementById('obLng').value)
            })
        });
        state.user = updated;
        applyRoleRouting();
        const resumeCart = state.pendingCheckout;
        const alertPid = state.pendingAlertProductId;
        closeAuthModal();
        showToast(`Welcome to ExoticFresh, ${updated.fullName}!`);
        if (alertPid) await subscribeRestockAlert(alertPid);
        if (resumeCart) openCartDrawer();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function signOut() {
    await api('/api/auth/logout', { method: 'POST' });
    state.user = null;
    state.alertProductIds = new Set();
    applyRoleRouting();
    showCustomerView('shop');
    await Promise.all([loadBanners(), loadCustomerProducts()]);
    showToast('You have signed out.');
}

// ============================================================================
// CUSTOMER PROFILE & SAVED ADDRESSES
// ============================================================================
function renderAccountView() {
    if (!state.user) return;
    document.getElementById('profPhone').value = state.user.phone || '';
    document.getElementById('profName').value = state.user.fullName || '';
    document.getElementById('profEmail').value = state.user.email || '';

    const list = document.getElementById('savedAddressesList');
    const addrs = state.user.addresses || [];
    if (!addrs.length) {
        list.innerHTML = `<p class="muted">No delivery addresses saved yet. Add your first Pune address.</p>`;
        return;
    }

    list.innerHTML = addrs.map(a => `
        <div class="address-card ${a.defaultAddress ? 'is-default' : ''}">
            <div>
                <div class="row-between">
                    <strong>${escapeHtml(a.label)}</strong>
                    ${a.defaultAddress ? '<span class="badge badge-green">Default</span>' : ''}
                </div>
                <p class="mt-8">${escapeHtml(a.addressLine)}</p>
                ${a.landmark ? `<div class="muted">Near ${escapeHtml(a.landmark)}</div>` : ''}
                <div class="muted">${escapeHtml(a.area)}, ${escapeHtml(a.city)} — ${escapeHtml(a.pincode)}</div>
                ${(a.latitude && a.longitude) || a.googleMapsLink
                    ? `<div class="mt-8"><span class="badge badge-blue">📍 Google location saved</span></div>` : ''}
            </div>
            <div class="address-actions">
                ${!a.defaultAddress ? `<button class="btn btn-sm btn-outline" onclick="setDefaultAddress(${a.id})">Make Default</button>` : ''}
                <button class="btn btn-sm btn-outline" onclick="openAddressModal(${a.id})">Edit</button>
                ${addrs.length > 1 ? `<button class="btn btn-sm btn-danger-outline" onclick="deleteAddress(${a.id})">Remove</button>` : ''}
            </div>
        </div>
    `).join('');
}

async function saveProfile(e) {
    e.preventDefault();
    try {
        state.user = await api('/api/auth/profile', {
            method: 'PUT',
            body: JSON.stringify({
                fullName: document.getElementById('profName').value,
                email: document.getElementById('profEmail').value
            })
        });
        applyRoleRouting();
        renderAccountView();
        showToast('Personal details updated.');
    } catch (err) {
        showToast(err.message, true);
    }
}

function openAddressModal(editId = null) {
    if (!state.user) { openAuthModal(); return; }
    document.getElementById('addressModal').classList.remove('hidden');
    document.getElementById('addrEditId').value = editId || '';
    document.getElementById('addressModalTitle').textContent = editId ? 'Edit Delivery Address' : 'Add Delivery Address';
    document.getElementById('addrCoordStatus').classList.add('hidden');

    if (editId) {
        const a = (state.user.addresses || []).find(x => x.id === editId);
        if (a) {
            document.getElementById('addrLabel').value = a.label;
            document.getElementById('addrArea').value = a.area;
            document.getElementById('addrPincode').value = a.pincode;
            document.getElementById('addrLine').value = a.addressLine;
            document.getElementById('addrLandmark').value = a.landmark || '';
            document.getElementById('addrMapsLink').value = a.googleMapsLink || '';
            document.getElementById('addrLat').value = a.latitude || '';
            document.getElementById('addrLng').value = a.longitude || '';
            document.getElementById('addrDefault').checked = a.defaultAddress;
            if (a.latitude && a.longitude) showCoordStatus('addr', a.latitude, a.longitude);
        }
    } else {
        document.getElementById('addrLabel').value = 'Shop';
        document.getElementById('addrArea').value = '';
        document.getElementById('addrPincode').value = '';
        document.getElementById('addrLine').value = '';
        document.getElementById('addrLandmark').value = '';
        document.getElementById('addrMapsLink').value = '';
        document.getElementById('addrLat').value = '';
        document.getElementById('addrLng').value = '';
        document.getElementById('addrDefault').checked = false;
    }
}
function closeAddressModal() { document.getElementById('addressModal').classList.add('hidden'); }

async function submitAddressForm(e) {
    e.preventDefault();
    const editId = document.getElementById('addrEditId').value;
    const payload = {
        label: document.getElementById('addrLabel').value,
        area: document.getElementById('addrArea').value,
        pincode: document.getElementById('addrPincode').value,
        addressLine: document.getElementById('addrLine').value,
        landmark: document.getElementById('addrLandmark').value,
        googleMapsLink: document.getElementById('addrMapsLink').value,
        latitude: parseNullableFloat(document.getElementById('addrLat').value),
        longitude: parseNullableFloat(document.getElementById('addrLng').value),
        defaultAddress: document.getElementById('addrDefault').checked
    };
    try {
        if (editId) {
            await api(`/api/addresses/${editId}`, { method: 'PUT', body: JSON.stringify(payload) });
            showToast('Address updated.');
        } else {
            await api('/api/addresses', { method: 'POST', body: JSON.stringify(payload) });
            showToast('New address saved.');
        }
        await refreshSessionAddresses();
        closeAddressModal();
        renderAccountView();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function setDefaultAddress(id) {
    state.user.addresses = await api(`/api/addresses/${id}/default`, { method: 'POST' });
    renderAccountView();
    showToast('Default delivery address updated.');
}

async function deleteAddress(id) {
    try {
        state.user.addresses = await api(`/api/addresses/${id}`, { method: 'DELETE' });
        renderAccountView();
        showToast('Address removed.');
    } catch (err) { showToast(err.message, true); }
}

async function refreshSessionAddresses() {
    const me = await api('/api/auth/me');
    if (me.authenticated) state.user = me.user;
}

function detectGoogleLocation(prefix) {
    if (!navigator.geolocation) {
        showToast('Location detection is unavailable in this browser. Paste a Google Maps link instead.', true);
        return;
    }
    showToast('Fetching your current Google Maps location...');
    navigator.geolocation.getCurrentPosition(
        pos => {
            const lat = Number(pos.coords.latitude.toFixed(6));
            const lng = Number(pos.coords.longitude.toFixed(6));
            document.getElementById(prefix + 'Lat').value = lat;
            document.getElementById(prefix + 'Lng').value = lng;
            document.getElementById(prefix + 'MapsLink').value = `https://www.google.com/maps?q=${lat},${lng}`;
            showCoordStatus(prefix, lat, lng);
            showToast('Google Maps location added!');
        },
        () => showToast('Location access denied. Open Google Maps and paste your link instead.', true),
        { enableHighAccuracy: true, timeout: 8000 }
    );
}

function showCoordStatus(prefix, lat, lng) {
    const el = document.getElementById(prefix + 'CoordStatus');
    el.classList.remove('hidden');
    el.innerHTML = `✅ Google location saved (<a href="https://www.google.com/maps?q=${lat},${lng}" target="_blank" rel="noopener" style="color:inherit;">View on Google Maps ↗</a>)`;
}

// ============================================================================
// CUSTOMER ORDERS (Partner Pre-Dispatch UPI/Cancel + Own-Fleet COD/UPI!)
// ============================================================================
async function loadCustomerOrders() {
    const orders = await api('/api/orders');
    const el = document.getElementById('customerOrdersList');
    if (!orders.length) {
        el.innerHTML = `<div class="panel"><p class="muted">You haven't placed any orders yet. Explore fresh exotic produce to order today!</p></div>`;
        return;
    }
    el.innerHTML = orders.map(o => {
        const balance = Math.round(Number(o.balanceDueAmount));
        const awaitingPartnerPay = o.status === 'AWAITING_PARTNER_BALANCE_50' && balance > 0;
        const ownFleetOut = o.status === 'OUT_FOR_DELIVERY' && o.codAllowed && balance > 0;
        const canCancel = ['PENDING_NEXT_DAY_STOCK', 'PENDING_PACKING_CONFIRMATION', 'AWAITING_PARTNER_BALANCE_50'].includes(o.status);

        return `
            <div class="order-card">
                <div class="order-top">
                    <div>
                        <strong style="font-size:17px;">${escapeHtml(o.orderNumber)}</strong>
                        <span class="badge badge-blue" style="margin-left:8px;">${o.orderType === 'INSTANT' ? 'Instant Today' : 'Next-Day Pre-Book'}</span>
                        <span class="badge ${o.status === 'CANCELLED_REFUNDED' ? 'badge-red' : awaitingPartnerPay ? 'badge-amber' : 'badge-green'}" style="margin-left:6px;">${formatStatus(o.status)}</span>
                        <div class="muted mt-8">${escapeHtml(o.deliveryAddress)} • Delivery: ${o.scheduledDeliveryDate}</div>
                    </div>
                    <div style="text-align:right;">
                        <strong style="font-size:18px;">₹${Math.round(Number(o.grandTotal))}</strong>
                        <div class="muted">
                            ${o.status === 'CANCELLED_REFUNDED'
                                ? `Refunded: ₹${Math.round(Number(o.refundedAmount))}`
                                : `Paid: ₹${Math.round(Number(o.paidAmount))} • Remaining: ₹${balance}`}
                        </div>
                    </div>
                </div>
                <div class="muted">
                    ${o.items.map(i => `${escapeHtml(i.productNameSnapshot)} (${escapeHtml(i.packagingSnapshot)})`).join(', ')}
                </div>

                ${awaitingPartnerPay ? `
                    <div class="pay-action-banner">
                        <div>
                            <strong>Stock is available! Pay remaining ₹${balance} for instant delivery partner dispatch.</strong>
                            <div class="muted">${escapeHtml(o.adminStockNote || 'Pay via UPI App, QR Code, or UPI ID — or cancel for a full refund of your first 50% advance.')}</div>
                        </div>
                        <div style="display:flex;gap:8px;flex-wrap:wrap;">
                            <button class="btn btn-primary" onclick="openQrModal(${o.id})">Pay ₹${balance} (UPI App / QR / UPI ID)</button>
                            <button class="btn btn-danger-outline" onclick="cancelPrebookOrder(${o.id}, ${Math.round(Number(o.paidAmount))})">Cancel &amp; Refund ₹${Math.round(Number(o.paidAmount))}</button>
                        </div>
                    </div>
                ` : ''}

                ${ownFleetOut ? `
                    <div class="pay-action-banner">
                        <div>
                            <strong>Out for delivery with ExoticFresh Fleet Driver: ${escapeHtml(o.assignedDriverName)} (${escapeHtml(o.assignedDriverPhone || '')})</strong>
                            <div class="muted">Pay remaining <strong>₹${balance}</strong> via <strong>Cash on Delivery</strong> to our driver, or pay online using UPI App, QR Code, or UPI ID.</div>
                        </div>
                        <button class="btn btn-primary" onclick="openQrModal(${o.id})">Pay ₹${balance} via UPI</button>
                    </div>
                ` : ''}

                ${o.deliveryProvider && !ownFleetOut ? `<div class="muted mt-12">🚚 Delivery: <strong>${escapeHtml(o.deliveryProvider)}</strong> (${escapeHtml(o.vehicleType || '')}) • Ref: ${escapeHtml(o.deliveryBookingRef || '')}</div>` : ''}

                <div class="order-actions">
                    <a class="btn btn-sm btn-outline" href="/api/orders/${o.id}/invoice.pdf" target="_blank">Download Bill (PDF)</a>
                    ${canCancel && !awaitingPartnerPay ? `<button class="btn btn-sm btn-danger-outline" onclick="cancelPrebookOrder(${o.id}, ${Math.round(Number(o.paidAmount))})">Cancel &amp; Refund ₹${Math.round(Number(o.paidAmount))}</button>` : ''}
                </div>
            </div>
        `;
    }).join('');
}

async function cancelPrebookOrder(orderId, refundAmt) {
    if (!confirm(`Cancel this pre-booking and receive a full refund of ₹${refundAmt}?`)) return;
    try {
        await api(`/api/orders/${orderId}/cancel-refund`, {
            method: 'POST',
            body: JSON.stringify({ reason: 'Cancelled by customer before dispatch' })
        });
        showToast(`Order cancelled! Full refund of ₹${refundAmt} initiated.`);
        loadCustomerOrders();
    } catch (err) { showToast(err.message, true); }
}

// ============================================================================
// ADMIN & FLEET DRIVER PORTAL
// ============================================================================
function showAdminView(view) {
    document.querySelectorAll('.aview').forEach(v => v.classList.remove('active'));
    document.querySelectorAll('.side-link').forEach(b => b.classList.remove('active'));
    const section = document.getElementById('aview-' + view);
    if (section) section.classList.add('active');
    const sideBtn = document.querySelector(`.side-link[data-aview="${view}"]`);
    if (sideBtn) sideBtn.classList.add('active');

    if (view === 'overview') loadAdminOverview();
    if (view === 'driver-deliveries' || view === 'driver-history') loadDriverPortal();
    if (view === 'customers') loadAdminCustomers();
    if (view === 'team') loadAdminTeam();
    if (view === 'orders') loadAdminOrders();
    if (view === 'catalogue') loadAdminProducts();
    if (view === 'settings') loadAdminSettings();
    if (view === 'delivery') loadAdminProviders();
}

// FLEET DRIVER PORTAL (Assigned Deliveries + Cash/UPI Collection Ledger)
async function loadDriverPortal() {
    try {
        const data = await api('/api/orders/driver/history');
        const activeOrders = (data.orders || []).filter(o => o.status === 'OUT_FOR_DELIVERY');

        const assignedEl = document.getElementById('driverAssignedList');
        if (!activeOrders.length) {
            assignedEl.innerHTML = `<div class="panel"><p class="muted">No active deliveries assigned to you right now.</p></div>`;
        } else {
            assignedEl.innerHTML = activeOrders.map(o => {
                const bal = Math.round(Number(o.balanceDueAmount));
                return `
                    <div class="order-card">
                        <div class="order-top">
                            <div>
                                <strong style="font-size:18px;">${escapeHtml(o.orderNumber)}</strong> — ${escapeHtml(o.customerName)}
                                <div class="muted mt-8">📞 ${escapeHtml(o.customerPhone)} • 📍 ${escapeHtml(o.deliveryAddress)}</div>
                            </div>
                            <div style="text-align:right;">
                                <strong style="font-size:19px;color:${bal > 0 ? '#b45309' : '#15803d'};">
                                    ${bal > 0 ? `Collect ₹${bal}` : 'Paid 100%'}
                                </strong>
                                <div class="muted">Total: ₹${Math.round(Number(o.grandTotal))} • Weight: ${o.totalWeightKg} kg</div>
                            </div>
                        </div>
                        <div class="muted">${o.items.map(i => `${escapeHtml(i.productNameSnapshot)} (${escapeHtml(i.packagingSnapshot)})`).join(', ')}</div>
                        <div class="order-actions">
                            ${bal > 0 ? `
                                <button class="btn btn-primary" onclick="driverCollectCash(${o.id}, ${bal})">💵 Received Cash (₹${bal}) &amp; Delivered</button>
                                <button class="btn btn-outline" onclick="openQrModal(${o.id})">📲 Show UPI QR / Confirm UPI Paid</button>
                            ` : `
                                <button class="btn btn-primary" onclick="markDelivered(${o.id})">📦 Mark Delivered</button>
                            `}
                            <a class="btn btn-outline" href="https://www.google.com/maps?q=${o.dropLat},${o.dropLng}" target="_blank" rel="noopener">🗺️ Navigate in Google Maps</a>
                        </div>
                    </div>
                `;
            }).join('');
        }

        document.getElementById('driverKpis').innerHTML = `
            <div class="kpi-card"><span>Active Deliveries</span><strong>${data.activeDeliveries}</strong></div>
            <div class="kpi-card"><span>Completed Deliveries</span><strong>${data.completedDeliveries}</strong></div>
            <div class="kpi-card"><span>Total Cash Collected</span><strong style="color:#b45309;">₹${Math.round(Number(data.totalCashCollected))}</strong></div>
            <div class="kpi-card"><span>Total UPI Collected</span><strong style="color:#15803d;">₹${Math.round(Number(data.totalUpiCollected))}</strong></div>
        `;

        const payments = data.payments || [];
        document.getElementById('driverLedgerTable').innerHTML = !payments.length
            ? `<p class="muted">No completed payment collections recorded yet.</p>`
            : `<div class="table-wrap"><table class="data-table">
                <thead><tr><th>Order</th><th>Payment Mode</th><th>Amount</th><th>Reference</th><th>Time</th></tr></thead>
                <tbody>
                    ${payments.map(p => `
                        <tr>
                            <td><strong>${escapeHtml(p.orderNumber)}</strong></td>
                            <td><span class="badge ${p.paymentMode === 'CASH_ON_DELIVERY' ? 'badge-amber' : 'badge-green'}">${formatStatus(p.paymentMode)}</span></td>
                            <td><strong>₹${Math.round(Number(p.amount))}</strong></td>
                            <td><code>${escapeHtml(p.gatewayReference || '')}</code></td>
                            <td class="muted">${new Date(p.createdAt).toLocaleString('en-IN')}</td>
                        </tr>
                    `).join('')}
                </tbody>
            </table></div>`;
    } catch (err) {
        showToast(err.message, true);
    }
}

async function driverCollectCash(orderId, amount) {
    if (!confirm(`Confirm you received ₹${amount} in CASH from the customer and delivered this order?`)) return;
    try {
        await api(`/api/orders/${orderId}/settle-balance`, {
            method: 'POST',
            body: JSON.stringify({ paymentMethod: 'CASH_ON_DELIVERY' })
        });
        showToast(`Cash payment of ₹${amount} recorded in your Driver Payment History!`);
        loadDriverPortal();
    } catch (err) { showToast(err.message, true); }
}

async function loadAdminOverview() {
    const [rep, customers, orders] = await Promise.all([
        api('/api/orders/reports/summary'),
        api('/api/admin/customers'),
        api('/api/orders')
    ]);
    document.getElementById('adminKpis').innerHTML = `
        <div class="kpi-card"><span>Registered Customers</span><strong>${customers.length}</strong></div>
        <div class="kpi-card"><span>Total Orders</span><strong>${rep.totalOrders}</strong></div>
        <div class="kpi-card"><span>Needs Attention</span><strong style="color:#b45309;">${rep.pendingAdminAction}</strong></div>
        <div class="kpi-card"><span>Collected Payments</span><strong>₹${Math.round(Number(rep.totalCollected))}</strong></div>
        <div class="kpi-card"><span>Pending 50% Balance</span><strong style="color:#dc2626;">₹${Math.round(Number(rep.outstandingBalance50Pct))}</strong></div>
    `;

    const recentEl = document.getElementById('adminOverviewOrders');
    if (!orders.length) {
        recentEl.innerHTML = `<p class="muted">No orders yet.</p>`;
        return;
    }
    recentEl.innerHTML = `
        <div class="table-wrap">
            <table class="data-table">
                <thead><tr><th>Order</th><th>Customer</th><th>Type</th><th>Weight</th><th>Total</th><th>Status</th></tr></thead>
                <tbody>
                    ${orders.slice(0, 8).map(o => `
                        <tr>
                            <td><strong>${escapeHtml(o.orderNumber)}</strong></td>
                            <td>${escapeHtml(o.customerName)}<div class="muted">${escapeHtml(o.puneArea)}</div></td>
                            <td>${o.orderType === 'INSTANT' ? 'Instant' : 'Pre-Book'}</td>
                            <td>${o.totalWeightKg} kg</td>
                            <td>₹${Math.round(Number(o.grandTotal))}</td>
                            <td><span class="badge badge-blue">${formatStatus(o.status)}</span></td>
                        </tr>
                    `).join('')}
                </tbody>
            </table>
        </div>
    `;
}

async function loadAdminCustomers() {
    const customers = await api('/api/admin/customers');
    const el = document.getElementById('adminCustomersTable');
    if (!customers.length) {
        el.innerHTML = `<p class="muted">No customers have registered yet.</p>`;
        return;
    }
    el.innerHTML = `
        <div class="table-wrap">
            <table class="data-table">
                <thead>
                    <tr><th>Customer Name</th><th>WhatsApp Mobile</th><th>Email</th><th>Default Area / Pincode</th><th>Addresses</th><th>Google Location</th></tr>
                </thead>
                <tbody>
                    ${customers.map(c => `
                        <tr>
                            <td><strong>${escapeHtml(c.fullName)}</strong></td>
                            <td>${escapeHtml(c.phone)}</td>
                            <td>${c.email ? escapeHtml(c.email) : '<span class="muted">—</span>'}</td>
                            <td>${escapeHtml(c.defaultArea)} (${escapeHtml(c.defaultPincode)})</td>
                            <td>${c.savedAddressCount}</td>
                            <td>${c.hasExactLocation ? '<span class="badge badge-green">Saved</span>' : '<span class="badge badge-gray">Address Only</span>'}</td>
                        </tr>
                    `).join('')}
                </tbody>
            </table>
        </div>
    `;
}

async function loadAdminTeam() {
    const team = await api('/api/admin/team');
    document.getElementById('adminTeamTable').innerHTML = `
        <div class="table-wrap">
            <table class="data-table">
                <thead>
                    <tr><th>Name</th><th>WhatsApp Mobile</th><th>Role</th><th>Status</th><th>Action</th></tr>
                </thead>
                <tbody>
                    ${team.map(m => `
                        <tr>
                            <td><strong>${escapeHtml(m.fullName)}</strong>${m.email ? `<div class="muted">${escapeHtml(m.email)}</div>` : ''}</td>
                            <td>${escapeHtml(m.phone)}</td>
                            <td><span class="badge ${m.role === 'SUPER_ADMIN' ? 'badge-green' : m.role === 'DELIVERY_DRIVER' ? 'badge-amber' : 'badge-blue'}">${escapeHtml(m.roleLabel)}</span></td>
                            <td><span class="badge ${m.active ? 'badge-green' : 'badge-red'}">${m.active ? 'Active' : 'Disabled'}</span></td>
                            <td>
                                ${m.role === 'SUPER_ADMIN'
                                    ? '<span class="muted">Primary Owner</span>'
                                    : `<button class="btn btn-sm ${m.active ? 'btn-danger-outline' : 'btn-outline'}"
                                               onclick="toggleStaffActive(${m.id}, ${!m.active})">
                                           ${m.active ? 'Deactivate' : 'Activate'}
                                       </button>`}
                            </td>
                        </tr>
                    `).join('')}
                </tbody>
            </table>
        </div>
    `;
}

function openStaffModal() { document.getElementById('staffModal').classList.remove('hidden'); }
function closeStaffModal() { document.getElementById('staffModal').classList.add('hidden'); }

async function submitNewStaff(e) {
    e.preventDefault();
    try {
        await api('/api/admin/team', {
            method: 'POST',
            body: JSON.stringify({
                fullName: document.getElementById('stName').value,
                phone: document.getElementById('stPhone').value,
                email: document.getElementById('stEmail').value,
                role: document.getElementById('stRole').value
            })
        });
        e.target.reset();
        closeStaffModal();
        showToast('Team member created! They can now sign in via WhatsApp OTP.');
        await loadAdminTeam();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function toggleStaffActive(id, active) {
    try {
        await api(`/api/admin/team/${id}`, {
            method: 'PUT',
            body: JSON.stringify({ active })
        });
        showToast(active ? 'Team member activated.' : 'Team member deactivated.');
        await loadAdminTeam();
    } catch (err) { showToast(err.message, true); }
}

async function loadAdminOrders() {
    const [orders, drivers] = await Promise.all([api('/api/orders'), api('/api/admin/drivers')]);
    state.drivers = drivers;
    const el = document.getElementById('adminOrdersList');
    if (!orders.length) {
        el.innerHTML = `<div class="panel"><p class="muted">No orders placed yet.</p></div>`;
        return;
    }
    el.innerHTML = orders.map(o => {
        const balance = Math.round(Number(o.balanceDueAmount));
        const needsFulfillmentChoice = ['PENDING_NEXT_DAY_STOCK', 'PENDING_PACKING_CONFIRMATION', 'ESCALATED_URGENT'].includes(o.status);
        const awaitingPartnerPay = o.status === 'AWAITING_PARTNER_BALANCE_50' && balance > 0;
        const readyToDispatch = o.status === 'READY_FOR_DISPATCH' && balance === 0;
        const outWithFleet = o.status === 'OUT_FOR_DELIVERY' && o.codAllowed && balance > 0;
        const canDeliver = o.status === 'OUT_FOR_DELIVERY' && balance === 0;

        const driverOptions = drivers.length
            ? drivers.map(d => `<option value="${d.id}">${escapeHtml(d.fullName)} (${escapeHtml(d.phone)})</option>`).join('')
            : '';

        return `
            <div class="order-card ${o.status === 'ESCALATED_URGENT' ? 'urgent' : ''}">
                <div class="order-top">
                    <div>
                        <strong style="font-size:17px;">${escapeHtml(o.orderNumber)}</strong> — ${escapeHtml(o.customerName)} (${escapeHtml(o.customerPhone)})
                        <div class="mt-8">
                            <span class="badge badge-blue">${o.orderType === 'INSTANT' ? 'Instant Today' : 'Next-Day Pre-Book'}</span>
                            <span class="badge ${o.status === 'CANCELLED_REFUNDED' ? 'badge-red' : awaitingPartnerPay ? 'badge-amber' : 'badge-green'}">${formatStatus(o.status)}</span>
                            <span class="badge badge-gray">${o.totalWeightKg} kg</span>
                            ${o.assignedDriverName ? `<span class="badge badge-amber">🚐 Driver: ${escapeHtml(o.assignedDriverName)}</span>` : ''}
                            ${o.finalPaymentMethod ? `<span class="badge badge-green">${formatStatus(o.finalPaymentMethod)}</span>` : ''}
                        </div>
                        <div class="muted mt-8">${escapeHtml(o.deliveryAddress)} • Scheduled: ${o.scheduledDeliveryDate}</div>
                    </div>
                    <div style="text-align:right;">
                        <strong style="font-size:18px;">₹${Math.round(Number(o.grandTotal))}</strong>
                        <div class="muted">
                            ${o.status === 'CANCELLED_REFUNDED'
                                ? `Refunded: ₹${Math.round(Number(o.refundedAmount))}`
                                : `Paid: ₹${Math.round(Number(o.paidAmount))} • Balance: ₹${balance}`}
                        </div>
                    </div>
                </div>
                <div class="muted">${o.items.map(i => `${escapeHtml(i.productNameSnapshot)} (${escapeHtml(i.packagingSnapshot)})`).join(', ')}</div>

                <div class="order-actions">
                    ${needsFulfillmentChoice ? `
                        <button class="btn btn-sm btn-primary" onclick="adminHandoverPartner(${o.id})">
                            🚚 Stock Ready → Handover to Delivery Partner (Request 50% UPI)
                        </button>
                        ${drivers.length ? `
                            <div class="driver-assign-bar">
                                <select id="driverSel-${o.id}">${driverOptions}</select>
                                <button class="btn btn-sm btn-outline" onclick="adminAssignOwnDriver(${o.id})">
                                    🚐 Assign Own Fleet Driver (COD + UPI)
                                </button>
                            </div>
                        ` : `
                            <button class="btn btn-sm btn-outline" onclick="showAdminView('team')">+ Add Fleet Driver in Team &amp; Roles</button>
                        `}
                    ` : ''}

                    ${awaitingPartnerPay ? `
                        <button class="btn btn-sm btn-primary" onclick="openQrModal(${o.id})">📲 Confirm 50% UPI &amp; Dispatch Partner</button>
                        <button class="btn btn-sm btn-outline" onclick="sendBalanceReminder(${o.id})">🔔 Send WhatsApp Reminder</button>
                    ` : ''}

                    ${outWithFleet ? `
                        <button class="btn btn-sm btn-primary" onclick="adminCollectCash(${o.id}, ${balance})">💵 Mark Cash Paid (₹${balance})</button>
                        <button class="btn btn-sm btn-outline" onclick="openQrModal(${o.id})">📲 Confirm UPI Paid</button>
                    ` : ''}

                    ${readyToDispatch ? `
                        <button class="btn btn-sm btn-primary" onclick="assignDelivery(${o.id}, 'AUTO_EXTERNAL')">🚚 Handover to Delivery Partner</button>
                    ` : ''}

                    ${canDeliver ? `<button class="btn btn-sm btn-primary" onclick="markDelivered(${o.id})">📦 Mark Delivered</button>` : ''}
                    <a class="btn btn-sm btn-outline" href="/api/orders/${o.id}/invoice.pdf" target="_blank">Bill PDF</a>
                </div>
            </div>
        `;
    }).join('');
}

async function adminHandoverPartner(orderId) {
    const note = prompt('Optional stock message to send customer on WhatsApp:', 'Fresh stock is ready! Pay remaining 50% via UPI to get instant partner delivery, or cancel for full refund.');
    if (note === null) return;
    try {
        await api(`/api/orders/${orderId}/handover-partner`, {
            method: 'POST',
            body: JSON.stringify({ providerCode: 'AUTO_EXTERNAL', adminNote: note })
        });
        showToast('Customer notified on WhatsApp to pay remaining 50% (or cancel for refund). Once paid, partner dispatch triggers automatically!');
        loadAdminOrders();
    } catch (err) { showToast(err.message, true); }
}

async function adminAssignOwnDriver(orderId) {
    const sel = document.getElementById('driverSel-' + orderId);
    const driverId = sel ? Number(sel.value) : null;
    if (!driverId) { showToast('Please select a Fleet Driver first.', true); return; }
    try {
        await api(`/api/orders/${orderId}/assign-driver`, {
            method: 'POST',
            body: JSON.stringify({ driverId, adminNote: 'Assigned to ExoticFresh Own Fleet Driver.' })
        });
        showToast('Order assigned to Fleet Driver! Customer notified on WhatsApp with Cash on Delivery & UPI options.');
        loadAdminOrders();
    } catch (err) { showToast(err.message, true); }
}

async function adminCollectCash(orderId, balance) {
    if (!confirm(`Mark ₹${balance} received in CASH and complete delivery?`)) return;
    await api(`/api/orders/${orderId}/settle-balance`, {
        method: 'POST',
        body: JSON.stringify({ paymentMethod: 'CASH_ON_DELIVERY' })
    });
    showToast('Cash payment recorded!');
    loadAdminOrders();
}

async function sendBalanceReminder(orderId) {
    await api(`/api/orders/${orderId}/remind-balance`, { method: 'POST' });
    showToast('Payment reminder sent on WhatsApp.');
}

async function assignDelivery(orderId, providerCode) {
    try {
        await api(`/api/orders/${orderId}/assign-delivery`, { method: 'POST', body: JSON.stringify({ providerCode }) });
        showToast('Delivery assigned and dispatched!');
        loadAdminOrders();
    } catch (err) { showToast(err.message, true); }
}

async function markDelivered(orderId) {
    await api(`/api/orders/${orderId}/mark-delivered`, { method: 'POST' });
    showToast('Order marked delivered.');
    if (state.user && state.user.role === 'DELIVERY_DRIVER') loadDriverPortal();
    else loadAdminOrders();
}

// ============================================================================
// ADMIN PRODUCT CARD MANAGEMENT (Photo URL / File Upload / Pack Brackets)
// ============================================================================
async function loadAdminProducts() {
    state.adminProducts = await api('/api/products/admin');
    document.getElementById('adminProductsList').innerHTML = `
        <div class="table-wrap">
            <table class="data-table">
                <thead><tr><th>Card</th><th>Rate &amp; Packs</th><th>Available Stock</th><th>Status</th><th>Actions</th></tr></thead>
                <tbody>
                    ${state.adminProducts.map(p => `
                        <tr>
                            <td style="display:flex;align-items:center;gap:12px;">
                                <img class="admin-thumb" src="${escapeHtml(p.imageUrl || '')}" alt="" onerror="this.style.display='none'" />
                                <div>
                                    <strong>${escapeHtml(p.name)}</strong>
                                    <div class="muted">${escapeHtml(p.category)}</div>
                                </div>
                            </td>
                            <td>
                                <strong>₹${Math.round(Number(p.basePrice))} / ${escapeHtml(p.packagingLabel)}</strong>
                                <div class="muted">${(p.packOptions || []).map(o => escapeHtml(o.label)).join(' • ')}</div>
                            </td>
                            <td><strong>${p.availableUnits}</strong> <span class="muted">(On-hand: ${p.onHandUnits})</span></td>
                            <td><span class="badge ${p.hidden ? 'badge-gray' : 'badge-green'}">${p.hidden ? 'Hidden' : 'Visible'}</span></td>
                            <td style="display:flex;gap:8px;flex-wrap:wrap;">
                                <button class="btn btn-sm btn-outline" onclick="openProductModal(${p.id})">Edit Card</button>
                                <button class="btn btn-sm btn-outline" onclick="adminStockChange(${p.id}, 'farmer-receipt')">+ Stock</button>
                                <button class="btn btn-sm btn-danger-outline" onclick="adminStockChange(${p.id}, 'wastage')">- Wastage</button>
                            </td>
                        </tr>
                    `).join('')}
                </tbody>
            </table>
        </div>
    `;
}

function openProductModal(editId = null) {
    document.getElementById('productModal').classList.remove('hidden');
    document.getElementById('npEditId').value = editId || '';
    document.getElementById('productModalTitle').textContent = editId ? 'Edit Product Card' : 'Add Product Card';
    document.getElementById('npStockField').classList.toggle('hidden', Boolean(editId));
    document.getElementById('npImageFile').value = '';

    if (editId) {
        const p = state.adminProducts.find(x => x.id === editId);
        if (p) {
            document.getElementById('npName').value = p.name;
            document.getElementById('npDesc').value = p.description || '';
            document.getElementById('npCategory').value = p.category;
            document.getElementById('npPricingUnit').value = p.pricingUnit || 'KG';
            document.getElementById('npPrice').value = Math.round(Number(p.basePrice));
            document.getElementById('npWeight').value = p.weightPerUnitKg;
            document.getElementById('npImageUrl').value = p.imageUrl || '';
            document.getElementById('npPacks').value = p.packOptionsCsv || '0.25:250 g,0.5:500 g,1:1 kg,5:5 kg';
            document.getElementById('npWholesale').checked = p.wholesaleEligible;
            document.getElementById('npVisible').checked = !p.hidden && p.active;
            previewProductPhoto();
        }
    } else {
        document.getElementById('npName').value = '';
        document.getElementById('npDesc').value = '';
        document.getElementById('npCategory').value = 'Exotic Vegetables';
        document.getElementById('npPricingUnit').value = 'KG';
        document.getElementById('npPrice').value = 140;
        document.getElementById('npWeight').value = 1.0;
        document.getElementById('npStock').value = 25;
        document.getElementById('npImageUrl').value = '';
        document.getElementById('npPacks').value = '0.25:250 g,0.5:500 g,1:1 kg,5:5 kg';
        document.getElementById('npWholesale').checked = true;
        document.getElementById('npVisible').checked = true;
        previewProductPhoto();
    }
}
function closeProductModal() { document.getElementById('productModal').classList.add('hidden'); }

function applyDefaultPackPreset() {
    const u = document.getElementById('npPricingUnit').value;
    if (u === 'PIECE') {
        document.getElementById('npPacks').value = '1:1 piece,2:2 pieces,5:5 pieces,10:10 pieces';
        document.getElementById('npWeight').value = 0.5;
    } else if (u === 'BUNCH') {
        document.getElementById('npPacks').value = '1:1 bunch,2:2 bunches,5:5 bunches,10:10 bunches';
        document.getElementById('npWeight').value = 0.2;
    } else {
        document.getElementById('npPacks').value = '0.25:250 g,0.5:500 g,1:1 kg,5:5 kg';
        document.getElementById('npWeight').value = 1.0;
    }
}

function previewProductPhoto() {
    const url = document.getElementById('npImageUrl').value.trim();
    const img = document.getElementById('npImagePreview');
    if (url) {
        img.src = url;
        img.classList.remove('hidden');
    } else {
        img.classList.add('hidden');
    }
}

async function uploadProductImageFile(input) {
    if (!input.files || !input.files[0]) return;
    const fd = new FormData();
    fd.append('file', input.files[0]);
    try {
        const res = await api('/api/products/upload-image', { method: 'POST', body: fd });
        document.getElementById('npImageUrl').value = res.imageUrl;
        previewProductPhoto();
        showToast('Photo uploaded!');
    } catch (err) { showToast(err.message, true); }
}

async function submitProductForm(e) {
    e.preventDefault();
    const editId = document.getElementById('npEditId').value;
    const unit = document.getElementById('npPricingUnit').value;
    const baseLabel = unit === 'PIECE' ? '1 piece' : (unit === 'BUNCH' ? '1 bunch' : '1 kg');
    const visible = document.getElementById('npVisible').checked;

    const productPayload = {
        name: document.getElementById('npName').value,
        description: document.getElementById('npDesc').value,
        category: document.getElementById('npCategory').value,
        pricingUnit: unit,
        packagingLabel: baseLabel,
        packOptionsCsv: document.getElementById('npPacks').value,
        weightPerUnitKg: Number(document.getElementById('npWeight').value),
        basePrice: Number(document.getElementById('npPrice').value),
        imageUrl: document.getElementById('npImageUrl').value.trim(),
        wholesaleEligible: document.getElementById('npWholesale').checked,
        active: visible,
        hidden: !visible
    };

    try {
        if (editId) {
            await api(`/api/products/${editId}`, { method: 'PUT', body: JSON.stringify(productPayload) });
            showToast('Product card updated live!');
        } else {
            await api('/api/products', {
                method: 'POST',
                body: JSON.stringify({ product: productPayload, initialStock: Number(document.getElementById('npStock').value) })
            });
            showToast('New product card published live!');
        }
        closeProductModal();
        loadAdminProducts();
    } catch (err) { showToast(err.message, true); }
}

async function adminStockChange(productId, endpoint) {
    const qty = prompt(endpoint === 'farmer-receipt' ? 'Add fresh stock (kg / pieces / bunches):' : 'Log wastage quantity:', '10');
    if (!qty || isNaN(Number(qty))) return;
    try {
        await api(`/api/inventory/${endpoint}`, {
            method: 'POST',
            body: JSON.stringify({ productId, quantityUnits: Number(qty), note: 'Updated via portal' })
        });
        showToast(endpoint === 'farmer-receipt' ? 'Stock added & waiting customers notified on WhatsApp!' : 'Wastage recorded.');
        loadAdminProducts();
    } catch (err) { showToast(err.message, true); }
}

// Settings & Providers
async function loadAdminSettings() {
    const [s, rules] = await Promise.all([api('/api/settings'), api('/api/pricing/rules')]);
    document.getElementById('setWholesaleMode').value = s.wholesaleThresholdMode;
    document.getElementById('setWholesaleMin').value = s.wholesaleMinOrderThreshold;
    document.getElementById('setBulkThreshold').value = s.bulkWeightThresholdKg;
    document.getElementById('setEscalationPolicy').value = s.bulkEscalationPolicy;
    document.getElementById('setUpiVpa').value = s.upiVpa;
    document.getElementById('setAdminWa').value = s.adminWhatsapp;
    document.getElementById('setOwnerWa').value = s.ownerBackupWhatsapp;

    document.getElementById('wholesaleRulesList').innerHTML = rules.map(r => `
        <div class="row-between" style="padding:12px 0;border-bottom:1px solid #edf2ee;">
            <div>
                <strong>${escapeHtml(r.name)}</strong>
                <div class="muted">${r.thresholdType === 'ITEM_QUANTITY' ? 'Min Packs' : 'Min KG'}: ${r.minThreshold} • ${r.discountPercent}% off</div>
            </div>
            <button class="btn btn-sm btn-danger-outline" onclick="deleteRule(${r.id})">Remove</button>
        </div>
    `).join('');
}

async function saveSettings(e) {
    e.preventDefault();
    await api('/api/settings', {
        method: 'PUT',
        body: JSON.stringify({
            wholesaleThresholdMode: document.getElementById('setWholesaleMode').value,
            wholesaleMinOrderThreshold: Number(document.getElementById('setWholesaleMin').value),
            bulkWeightThresholdKg: Number(document.getElementById('setBulkThreshold').value),
            bulkEscalationPolicy: document.getElementById('setEscalationPolicy').value,
            upiVpa: document.getElementById('setUpiVpa').value,
            adminWhatsapp: document.getElementById('setAdminWa').value,
            ownerBackupWhatsapp: document.getElementById('setOwnerWa').value
        })
    });
    showToast('Settings saved.');
}

async function addWholesaleRule(e) {
    e.preventDefault();
    await api('/api/pricing/rules', {
        method: 'POST',
        body: JSON.stringify({
            name: document.getElementById('wrName').value,
            thresholdType: document.getElementById('wrType').value,
            minThreshold: Number(document.getElementById('wrMin').value),
            discountPercent: Number(document.getElementById('wrPct').value),
            active: true
        })
    });
    e.target.reset();
    showToast('Discount slab added.');
    loadAdminSettings();
}

async function deleteRule(id) {
    await api(`/api/pricing/rules/${id}`, { method: 'DELETE' });
    loadAdminSettings();
}

async function loadAdminProviders() {
    const providers = await api('/api/delivery/providers');
    document.getElementById('providersList').innerHTML = `
        <div class="table-wrap">
            <table class="data-table">
                <thead><tr><th>Partner</th><th>Vehicles</th><th>Max Weight</th><th>Status</th></tr></thead>
                <tbody>
                    ${providers.map(p => `
                        <tr>
                            <td><strong>${escapeHtml(p.displayName)}</strong><div class="muted">${escapeHtml(p.apiDocsHint)}</div></td>
                            <td>${escapeHtml(p.supportedVehicles)}</td>
                            <td>${p.maxWeightKg} kg</td>
                            <td>
                                <label class="checkbox-label">
                                    <input type="checkbox" ${p.enabled ? 'checked' : ''}
                                           onchange="toggleProvider(${p.id}, this.checked, ${p.priorityOrder})" />
                                    ${p.enabled ? 'Active' : 'Paused'}
                                </label>
                            </td>
                        </tr>
                    `).join('')}
                </tbody>
            </table>
        </div>
    `;
}

async function toggleProvider(id, enabled, priorityOrder) {
    await api(`/api/delivery/providers/${id}`, {
        method: 'PUT',
        body: JSON.stringify({ enabled, simulateFailure: false, priorityOrder })
    });
    showToast('Delivery partner updated.');
    loadAdminProviders();
}

// ============================================================================
// MULTI-OPTION PAYMENT MODAL (UPI App + QR Code + UPI ID + Fleet COD)
// ============================================================================
async function openQrModal(orderId) {
    const data = await api(`/api/orders/${orderId}/balance-qr`);
    document.getElementById('qrModal').classList.remove('hidden');
    const body = document.getElementById('qrModalBody');
    if (data.settled) {
        body.innerHTML = `<p>Order <strong>${escapeHtml(data.orderNumber)}</strong> is already 100% paid.</p>`;
        return;
    }
    const amt = Math.round(Number(data.balanceDue));
    body.innerHTML = `
        <div class="row-between">
            <span class="muted">Order <strong>${escapeHtml(data.orderNumber)}</strong></span>
            <strong style="font-size:22px;color:#14532d;">₹${amt}</strong>
        </div>
        <div class="upi-pay-grid">
            <div class="qr-center">
                <img src="${data.qrDataUri}" alt="UPI QR Code" width="210" height="210" />
                <div class="muted">Scan with GPay / PhonePe / Paytm</div>
            </div>
            <div class="upi-options-stack">
                <a class="btn btn-primary btn-full" href="${escapeHtml(data.upiUri)}">📱 Pay via UPI App (₹${amt})</a>
                <div class="upi-id-box">
                    <span>UPI ID: <code>${escapeHtml(data.upiVpa)}</code></span>
                    <button type="button" class="btn btn-sm btn-outline" onclick="copyUpiId('${escapeJs(data.upiVpa)}')">Copy</button>
                </div>
                <button class="btn btn-outline btn-full" onclick="confirmBalancePayment(${orderId}, 'UPI_QR')">✅ Confirm UPI QR Paid</button>
                <button class="btn btn-outline btn-full" onclick="confirmBalancePayment(${orderId}, 'UPI_APP')">✅ Confirm UPI App Paid</button>
                <button class="btn btn-outline btn-full" onclick="confirmBalancePayment(${orderId}, 'UPI_ID')">✅ Confirm UPI ID Paid</button>
                ${data.codAllowed && state.user && state.user.staff
                    ? `<button class="btn btn-warn btn-full" onclick="confirmBalancePayment(${orderId}, 'CASH_ON_DELIVERY')">💵 Mark Paid in Cash</button>`
                    : (data.codAllowed ? `<div class="muted">💵 Or pay ₹${amt} in Cash directly to driver ${escapeHtml(data.assignedDriverName)}.</div>` : '')}
            </div>
        </div>
    `;
}
function closeQrModal() { document.getElementById('qrModal').classList.add('hidden'); }

function copyUpiId(vpa) {
    navigator.clipboard?.writeText(vpa);
    showToast(`Copied UPI ID: ${vpa}`);
}

async function confirmBalancePayment(orderId, paymentMethod) {
    try {
        const updated = await api(`/api/orders/${orderId}/settle-balance`, {
            method: 'POST',
            body: JSON.stringify({ paymentMethod })
        });
        closeQrModal();
        showToast(updated.status === 'OUT_FOR_DELIVERY'
            ? `Payment confirmed (${formatStatus(paymentMethod)})! Handed over to Delivery Partner!`
            : `Payment confirmed (${formatStatus(paymentMethod)})! Order completed.`);
        if (state.user && state.user.role === 'DELIVERY_DRIVER') loadDriverPortal();
        else if (state.user && state.user.staff) loadAdminOrders();
        else loadCustomerOrders();
    } catch (err) { showToast(err.message, true); }
}

// Helpers
function parseNullableFloat(v) {
    if (v === null || v === undefined || String(v).trim() === '') return null;
    const n = Number(v);
    return Number.isFinite(n) ? n : null;
}

function formatStatus(s) {
    const labels = {
        PENDING_NEXT_DAY_STOCK: 'Arranging Tomorrow Stock',
        PENDING_PACKING_CONFIRMATION: 'Pending Delivery Choice',
        AWAITING_PARTNER_BALANCE_50: 'Pay Remaining 50% (Partner)',
        READY_FOR_DISPATCH: 'Ready for Dispatch',
        OUT_FOR_DELIVERY: 'Out for Delivery',
        DELIVERED: 'Delivered',
        CANCELLED_REFUNDED: 'Cancelled & Refunded',
        ESCALATED_URGENT: 'Urgent Attention Needed',
        CASH_ON_DELIVERY: 'Cash on Delivery',
        UPI_APP: 'UPI App',
        UPI_QR: 'UPI QR Code',
        UPI_ID: 'UPI ID'
    };
    return labels[s] || (s || '').replaceAll('_', ' ');
}

function escapeHtml(str) {
    return String(str ?? '').replace(/[&<>"']/g, c => ({
        '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    }[c]));
}

function escapeJs(str) {
    return String(str ?? '').replace(/'/g, "\\'");
}

initApp();
