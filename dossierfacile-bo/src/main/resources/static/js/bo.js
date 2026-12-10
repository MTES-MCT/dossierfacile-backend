$(document).ready(function () {

    setTimeout(function () {
        $('#successMessage').fadeOut('fast');
    }, 5000); // <-- time in milliseconds

    $(function () {
        setTimeout(function () {
            $("#hideDiv").fadeOut(1500);
        }, 4000)

    })
    $('#apartmentSharingTable').DataTable({
        "processing": true,
        "serverSide": true,
        "pageLength": 10,
        "searching": false,
        "sort": false,
        "info": true,
        "ajax": {
            "url": "/bo/colocation/table",
            "method": "get",
            "dataSrc": function (response) {

                var data = response.data; // your data list
                var all = [];
                for (var i = 0; i < data.length; i++) {
                    var row = {
                        rows: response.start + i + 1,
                        id: data[i].id,
                        userApiId: data[i].userApiId,
                        partnerId: data[i].partnerId,
                        creationDate: data[i].creationDate,
                        firstName: data[i].firstName,
                        lastName: data[i].lastName,
                        numberOfTenants: data[i].numberOfTenants,
                        numberOfCompleteRegister: data[i].numberOfCompleteRegister,
                        status: data[i].status,

                    };
                    all.push(row);
                }
                return all;
            }

        },
        "columns": [
            {
                "mRender": function (data, type, row) {
                    var show = '<span>' + row.id + '</span><br/>';
                    if (row.userApiId != null) {
                        if (row.partnerId != null) {
                            show += '<span class="label label-info">' + row.partnerId + '</span>'
                        } else {
                            show += '<span class="label label-info">api</span>'
                        }
                    }
                    return show;
                }
            },
            {"data": "creationDate"},
            {"data": "firstName"},
            {"data": "lastName"},
            {"data": "numberOfTenants"},
            {"data": "numberOfCompleteRegister"},
            {"data": "status"},
            {
                "mRender": function (data, type, row) {
                    return '<a class="fa fa-eye nounderline"' +
                        'href="/bo/colocation/' + row.id + '">';
                }
            }
        ]
    });

});

document.addEventListener('shown.bs.modal', function (event) {
    const modal = event.target;
    if (!modal.id?.startsWith('deleteFileModal-')) {
        return;
    }
    const img = modal.querySelector('img[data-preview-url]');
    if (!img || img.dataset.previewLoaded === 'true') {
        return;
    }
    img.src = img.dataset.previewUrl;
    img.dataset.previewLoaded = 'true';
});

if (/[?&]design=/.test(globalThis.location.search)) {
    const cleanUrl = new URL(globalThis.location.href);
    cleanUrl.searchParams.delete('design');
    globalThis.history.replaceState(globalThis.history.state, '', cleanUrl);
}

document.addEventListener('click', function (event) {
    if (!event.target.closest('#switchToNewDesign')) {
        return;
    }
    event.preventDefault();
    const url = new URL(globalThis.location.href);
    url.searchParams.set('design', 'nouveau');
    globalThis.location.assign(url);
});
