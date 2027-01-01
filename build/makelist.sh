# After build2.sh: refreshes the names of our own code in the speed list, makes the list for exactly this app and puts it in. "OUT=… bash makelist.sh"
set -e; OUT=${OUT:-$PWD/try}; export OUT
(cd cls; find de app/local/design app/morphe/extension/shared/patches app/morphe/extension/shared/ui app/morphe/extension/shared/settings -name '*.class' | sed 's/\.class$//; s/^/HPL/; s/$/;->*/') | sort > own_list.txt
grep -v -x -F -f own_list.txt merged.txt > m2.txt; cat own_list.txt >> m2.txt; mv m2.txt merged.txt
bash speedlist.sh $OUT.apk | tail -1; bash withprofile.sh | tail -2
